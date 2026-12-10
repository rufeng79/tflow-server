package com.tflow.app.bpm.server.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.tflow.app.bpm.server.config.FileStorageProperties;
import com.tflow.app.bpm.server.dto.FileInfo;
import com.tflow.app.bpm.server.entity.SysFile;
import com.tflow.app.bpm.server.mapper.normal.SysFileMapper;
import com.tflow.app.bpm.server.service.FileService;
import com.tflow.app.bpm.server.support.file.FileStorage;
import com.tflow.function.common.context.TenantContextHolder;
import com.tflow.function.common.security.UserUtils;
import com.tflow.web.exception.BizException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 附件服务实现。
 *
 * <p>上传路径：校验（大小 / 扩展名 / 文件头）→ 落临时文件并算 sha256
 * → 写入对象存储 → 落 {@code bpm_file}（临时态）。
 *
 * <p>对象 key 一律 {@code {tenantId}/{yyyyMM}/{uuid}.{ext}}：租户前缀保证桶内隔离，
 * 也方便按租户做生命周期策略或归档。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileServiceImpl implements FileService {

    private static final DateTimeFormatter KEY_MONTH = DateTimeFormatter.ofPattern("yyyyMM");

    /** 常见格式的文件头签名，用于拦截「改扩展名」的伪造成本极低的上传 */
    private static final Map<String, byte[]> SIGNATURES = buildSignatures();

    private final SysFileMapper fileMapper;
    private final FileStorage fileStorage;
    private final FileStorageProperties properties;

    @Override
    public FileInfo upload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException("FILE-400", "bpm.error.upload.file.empty");
        }
        String originalName = sanitizeName(file.getOriginalFilename());
        String ext = extensionOf(originalName);
        if (!StringUtils.hasText(ext)) {
            throw new BizException("FILE-400", "bpm.error.file.extension.missing");
        }
        validateSize(file.getSize());
        validateExtension(ext);

        Path temp = null;
        try {
            temp = Files.createTempFile("bpm-file-", ".tmp");
            String sha256 = copyAndDigest(file, temp);
            validateSignature(temp, ext);

            String contentType = StringUtils.hasText(file.getContentType())
                    ? file.getContentType() : "application/octet-stream";
            String key = buildKey(ext);
            fileStorage.put(key, temp, contentType);

            SysFile entity = new SysFile();
            entity.setFileKey(key);
            entity.setOriginalName(originalName);
            entity.setExt(ext);
            entity.setContentType(contentType);
            entity.setSize(file.getSize());
            entity.setSha256(sha256);
            entity.setStorageType(fileStorage.type());
            entity.setBucket(bucketOfCurrentStorage());
            entity.setStatus(SysFile.STATUS_TEMPORARY);
            entity.setUploaderId(UserUtils.currentUserId());
            entity.setUploaderName(UserUtils.currentUsername());
            fileMapper.insert(entity);

            log.debug("附件上传成功 id={} key={} size={}", entity.getId(), key, entity.getSize());
            return toInfo(entity);
        } catch (IOException e) {
            log.error("附件上传失败 name={}", originalName, e);
            throw new BizException("FILE-500", "bpm.error.file.upload.failed");
        } finally {
            deleteQuietly(temp);
        }
    }

    @Override
    public SysFile load(Long id) {
        SysFile file = fileMapper.selectById(id);
        if (file == null) {
            throw new BizException("FILE-404", "bpm.error.file.not.found");
        }
        if (Objects.equals(file.getStatus(), SysFile.STATUS_TEMPORARY)) {
            Long currentUserId = UserUtils.currentUserId();
            if (currentUserId != null && !currentUserId.equals(file.getUploaderId())) {
                throw new BizException("FILE-403", "bpm.error.file.access.denied");
            }
        }
        return file;
    }

    @Override
    public FileInfo get(Long id) {
        return toInfo(load(id));
    }

    @Override
    public InputStream openStream(SysFile file) {
        return fileStorage.get(file.getFileKey());
    }

    @Override
    @Transactional
    public void delete(Long id) {
        SysFile file = load(id);
        if (!Objects.equals(file.getStatus(), SysFile.STATUS_TEMPORARY)) {
            throw new BizException("FILE-409", "bpm.error.bound.attachment.delete.forbidden");
        }
        Long currentUserId = UserUtils.currentUserId();
        if (currentUserId != null && !currentUserId.equals(file.getUploaderId())) {
            throw new BizException("FILE-403", "bpm.error.attachment.delete.own.only");
        }
        fileMapper.deleteById(id);
        fileStorage.delete(file.getFileKey());
    }

    @Override
    @Transactional
    public void bindToTask(List<Long> fileIds, Long taskId) {
        bind(fileIds, SysFile.BIZ_TASK, taskId);
    }

    @Override
    @Transactional
    public void bindToInstance(List<Long> fileIds, Long instanceId) {
        bind(fileIds, SysFile.BIZ_INSTANCE, instanceId);
    }

    /**
     * 绑定公共逻辑：校验存在性 / 临时态 / 归属人，再按 {@code status=0} 原子更新
     *
     * <p>更新带 {@code status=0} 条件，并发下只有一个请求能成功；失败就抛异常，
     * 让上层的发起 / 审批事务整体回滚。
     */
    private void bind(List<Long> fileIds, String bizType, Long bizId) {
        if (CollectionUtils.isEmpty(fileIds) || bizId == null) {
            return;
        }
        List<Long> ids = fileIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return;
        }

        List<SysFile> files = fileMapper.selectList(
                new LambdaQueryWrapper<SysFile>().in(SysFile::getId, ids));
        if (files.size() != ids.size()) {
            throw new BizException("FILE-404", "bpm.error.attachment.not.found");
        }
        Long currentUserId = UserUtils.currentUserId();
        for (SysFile file : files) {
            if (!Objects.equals(file.getStatus(), SysFile.STATUS_TEMPORARY)) {
                throw new BizException("FILE-409", "附件「" + file.getOriginalName() + "」已被使用");
            }
            if (currentUserId != null && !currentUserId.equals(file.getUploaderId())) {
                throw new BizException("FILE-403", "bpm.error.attachment.bind.own.only");
            }
        }

        int updated = fileMapper.update(null, new LambdaUpdateWrapper<SysFile>()
                .in(SysFile::getId, ids)
                .eq(SysFile::getStatus, SysFile.STATUS_TEMPORARY)
                .set(SysFile::getStatus, SysFile.STATUS_BOUND)
                .set(SysFile::getBizType, bizType)
                .set(SysFile::getBizId, bizId)
                .set(SysFile::getUpdateBy, currentUserId)
                .set(SysFile::getUpdateTime, new Date()));
        if (updated != ids.size()) {
            // 并发下被别的请求绑走了：整个事务回滚，让前端重新上传
            throw new BizException("FILE-409", "bpm.error.attachment.status.changed");
        }
    }

    @Override
    public List<SysFile> listByIds(Collection<Long> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return List.of();
        }
        List<Long> distinct = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            return List.of();
        }
        return fileMapper.selectList(new LambdaQueryWrapper<SysFile>()
                .in(SysFile::getId, distinct)
                .eq(SysFile::getStatus, SysFile.STATUS_BOUND));
    }

    @Override
    public Map<Long, List<FileInfo>> listByBiz(String bizType, List<Long> bizIds) {
        List<SysFile> files = listBound(bizType, bizIds);
        Map<Long, List<FileInfo>> grouped = new HashMap<>();
        for (SysFile file : files) {
            grouped.computeIfAbsent(file.getBizId(), k -> new ArrayList<>()).add(toInfo(file));
        }
        return grouped;
    }

    @Override
    public List<SysFile> listBound(String bizType, Collection<Long> bizIds) {
        if (!StringUtils.hasText(bizType) || CollectionUtils.isEmpty(bizIds)) {
            return List.of();
        }
        List<Long> ids = bizIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        return fileMapper.selectList(new LambdaQueryWrapper<SysFile>()
                .eq(SysFile::getBizType, bizType)
                .in(SysFile::getBizId, ids)
                .eq(SysFile::getStatus, SysFile.STATUS_BOUND)
                .orderByAsc(SysFile::getId));
    }

    @Override
    @Transactional
    public int cleanExpiredTemporary() {
        Date before = new Date(System.currentTimeMillis()
                - properties.getTempRetentionHours() * 3600_000L);
        List<SysFile> expired = fileMapper.selectExpiredTemporary(before, 200);
        if (expired.isEmpty()) {
            return 0;
        }
        List<Long> ids = expired.stream().map(SysFile::getId).toList();
        // 先删对象再删记录：万一中途失败，留下的是「有记录没对象」，比重建对象容易发现
        for (SysFile file : expired) {
            fileStorage.delete(file.getFileKey());
        }
        fileMapper.deleteByIdsIgnoreTenant(ids);
        log.info("清理超时临时附件 {} 个", ids.size());
        return ids.size();
    }

    // ==================== 内部工具 ====================

    private String copyAndDigest(MultipartFile file, Path target) throws IOException {
        try (InputStream in = file.getInputStream();
             OutputStream out = Files.newOutputStream(target)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (DigestInputStream digestIn = new DigestInputStream(in, digest)) {
                digestIn.transferTo(out);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前 JVM 不支持 SHA-256", e);
        }
    }

    private void validateSize(long size) {
        if (size <= 0) {
            throw new BizException("FILE-400", "bpm.error.upload.file.empty");
        }
        if (size > properties.getMaxSize()) {
            throw new BizException("FILE-400",
                    "文件超过大小上限 " + (properties.getMaxSize() / 1024 / 1024) + "MB");
        }
    }

    private void validateExtension(String ext) {
        List<String> allowed = properties.getAllowedExtensions();
        if (!CollectionUtils.isEmpty(allowed)
                && allowed.stream().noneMatch(item -> item.equalsIgnoreCase(ext))) {
            throw new BizException("FILE-400", "不支持的文件类型：" + ext);
        }
    }

    /**
     * 校验文件头。签名表里没有的扩展名（txt / csv / webp 等）跳过。
     */
    private void validateSignature(Path file, String ext) throws IOException {
        byte[] expected = SIGNATURES.get(ext);
        if (expected == null) {
            return;
        }
        byte[] head = new byte[expected.length];
        int read;
        try (InputStream in = Files.newInputStream(file)) {
            read = in.readNBytes(head, 0, head.length);
        }
        if (read < expected.length || !Arrays.equals(head, expected)) {
            throw new BizException("FILE-400", "文件内容与扩展名不匹配：" + ext);
        }
    }

    private String buildKey(String ext) {
        Long tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            throw new BizException("FILE-500", "bpm.error.tenant.unknown");
        }
        return tenantId + "/" + LocalDate.now().format(KEY_MONTH) + "/"
                + UUID.randomUUID().toString().replace("-", "") + "." + ext;
    }

    private String bucketOfCurrentStorage() {
        return "s3".equals(fileStorage.type()) ? properties.getS3().getBucket() : null;
    }

    private FileInfo toInfo(SysFile file) {
        FileInfo info = new FileInfo();
        info.setId(file.getId());
        info.setName(file.getOriginalName());
        info.setSize(file.getSize());
        info.setContentType(file.getContentType());
        info.setExt(file.getExt());
        info.setUrl("/api/bpm-server/files/" + file.getId() + "/content");
        info.setUploaderName(file.getUploaderName());
        info.setCreateTime(file.getCreateTime());
        return info;
    }

    /**
     * 只取文件名，去掉浏览器可能带上的路径（如 {@code C:\fakepath\a.pdf}）
     */
    private String sanitizeName(String rawName) {
        String name = StringUtils.hasText(rawName) ? rawName.trim() : "unnamed";
        name = name.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        return name;
    }

    private String extensionOf(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return "";
        }
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private void deleteQuietly(Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("临时文件删除失败 {}", path);
        }
    }

    private static Map<String, byte[]> buildSignatures() {
        byte[] zip = {0x50, 0x4B, 0x03, 0x04};
        byte[] ole = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0,
                (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1};
        Map<String, byte[]> map = new HashMap<>();
        map.put("pdf", new byte[]{0x25, 0x50, 0x44, 0x46});
        map.put("png", new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A});
        map.put("jpg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});
        map.put("jpeg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});
        map.put("gif", new byte[]{0x47, 0x49, 0x46, 0x38});
        map.put("bmp", new byte[]{0x42, 0x4D});
        map.put("zip", zip);
        map.put("docx", zip);
        map.put("xlsx", zip);
        map.put("pptx", zip);
        map.put("doc", ole);
        map.put("xls", ole);
        map.put("ppt", ole);
        map.put("rar", new byte[]{0x52, 0x61, 0x72, 0x21, 0x1A, 0x07});
        map.put("7z", new byte[]{0x37, 0x7A, (byte) 0xBC, (byte) 0xAF, 0x27, 0x1C});
        return Map.copyOf(map);
    }
}
