package com.tflow.app.sys.server.service.impl;

import com.alibaba.excel.exception.ExcelRuntimeException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.sys.server.dto.SysmPostCreateRequest;
import com.tflow.app.sys.server.dto.SysmPostUpdateRequest;
import com.tflow.app.sys.server.entity.SysmPosition;
import com.tflow.app.sys.server.entity.SysmPost;
import com.tflow.app.sys.server.entity.SysmPostRole;
import com.tflow.app.sys.server.entity.SysmRole;
import com.tflow.app.sys.server.entity.SysmUserPost;
import com.tflow.app.sys.server.mapper.SysmPositionMapper;
import com.tflow.app.sys.server.mapper.SysmPostMapper;
import com.tflow.app.sys.server.mapper.SysmPostRoleMapper;
import com.tflow.app.sys.server.mapper.SysmRoleMapper;
import com.tflow.app.sys.server.mapper.SysmUserPostMapper;
import com.tflow.app.sys.server.response.SysmImportResult;
import com.tflow.app.sys.server.response.SysmPostResponse;
import com.tflow.app.sys.server.service.SysmDeptService;
import com.tflow.app.sys.server.service.SysmPostService;
import com.tflow.app.sys.server.service.SysUserPermissionSnapshotService;
import com.tflow.app.sys.server.support.ExcelSupport;
import com.tflow.app.sys.server.support.ImportCounter;
import com.tflow.app.sys.server.support.PostRedundantRefresher;
import com.tflow.app.sys.server.support.SystemErrors;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.function.common.zone.LocaleZoneContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 新版「系统管理」岗位服务实现 —— docs/API.md §16.11。
 *
 * <p>岗位挂在部门下、关联一个职务；用户挂岗位（{@code user_post}），
 * 岗位再挂角色（{@code post_role}）—— 权限链路是「用户 → 岗位 → 角色 → 权限」。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SysmPostServiceImpl extends ServiceImpl<SysmPostMapper, SysmPost> implements SysmPostService {

    /**
     * 合法的岗位状态：1 启用 0 停用
     */
    private static final Set<Integer> VALID_STATUS = Set.of(0, 1);

    /** 导出时状态列的中文文案（与部门导出的机构类型一致，Excel 内容不随语言切换） */
    private static final String STATUS_ENABLED_LABEL = "启用";
    private static final String STATUS_DISABLED_LABEL = "停用";

    private final SysmDeptService deptService;
    private final SysmPositionMapper positionMapper;
    private final SysmPostRoleMapper postRoleMapper;
    private final SysmRoleMapper roleMapper;
    private final SysmUserPostMapper userPostMapper;
    private final PostRedundantRefresher postRefresher;
    private final SysUserPermissionSnapshotService snapshotService;
    private final MessageSource messageSource;

    @Override
    public PageResponse<SysmPostResponse> listPosts(String postName, String postCode, Long deptId,
                                                    Long positionId, Integer status, int page, int size) {
        LambdaQueryWrapper<SysmPost> wrapper = buildWrapper(postName, postCode, deptId, positionId, status);
        wrapper.orderByAsc(SysmPost::getSort).orderByAsc(SysmPost::getId);

        Page<SysmPost> pageResult = baseMapper.selectPage(new Page<>(page, size), wrapper);
        List<SysmPostResponse> list = toResponses(pageResult.getRecords());
        fillUserCount(list);
        return new PageResponse<>(list, (int) pageResult.getCurrent(), (int) pageResult.getSize(), pageResult.getTotal());
    }

    @Override
    public List<SysmPostResponse> listAllPosts(Long deptId, Long positionId) {
        LambdaQueryWrapper<SysmPost> wrapper = buildWrapper(null, null, deptId, positionId, null);
        wrapper.orderByAsc(SysmPost::getSort).orderByAsc(SysmPost::getId);
        return toResponses(baseMapper.selectList(wrapper));
    }

    @Override
    @Transactional
    public SysmPostResponse createPost(SysmPostCreateRequest request) {
        SystemErrors.require(request.getDeptId() != null, "POST-400", "system.post.dept.required");
        SystemErrors.require(request.getPositionId() != null, "POST-400", "system.post.position.required");
        SystemErrors.requireText(request.getPostName(), "POST-400", "system.post.name.coderequired");
        SystemErrors.requireText(request.getPostCode(), "POST-400", "system.post.name.coderequired");
        SystemErrors.requireMaxLength(request.getPostName(), 100, "POST-400", "validation.postname.size");
        SystemErrors.requireMaxLength(request.getPostCode(), 50, "POST-400", "validation.postcode.size");
        requireDeptExists(request.getDeptId());
        requirePositionExists(request.getPositionId());
        SystemErrors.require(countByCode(request.getPostCode(), null) == 0, "POST-409", "system.post.code.exists");
        SystemErrors.require(countByName(request.getDeptId(), request.getPostName(), null) == 0,
                "POST-409", "system.post.name.exists");

        Integer status = request.getStatus() == null ? 1 : request.getStatus();
        SystemErrors.require(VALID_STATUS.contains(status), "POST-400", "system.post.status.invalid");

        SysmPost post = new SysmPost();
        post.setDeptId(request.getDeptId());
        post.setPositionId(request.getPositionId());
        post.setPostName(request.getPostName().trim());
        post.setPostCode(request.getPostCode().trim());
        post.setSort(request.getSort() == null ? 0 : request.getSort());
        post.setStatus(status);
        // 冗余组织列跟着部门走 —— 候选池按「发起人所在 = 公司 / 子公司 / 顶级部门」查岗位时直接用它
        postRefresher.fill(post);
        baseMapper.insert(post);
        return toResponse(post);
    }

    @Override
    @Transactional
    public SysmPostResponse updatePost(Long id, SysmPostUpdateRequest request) {
        SysmPost post = baseMapper.selectById(id);
        SystemErrors.require(post != null, "POST-404", "system.post.notfound");

        Long deptId = post.getDeptId();
        if (request.getDeptId() != null) {
            requireDeptExists(request.getDeptId());
            deptId = request.getDeptId();
        }
        if (request.getPositionId() != null) {
            requirePositionExists(request.getPositionId());
            post.setPositionId(request.getPositionId());
        }
        if (request.getPostCode() != null) {
            SystemErrors.requireMaxLength(request.getPostCode(), 50, "POST-400", "validation.postcode.size");
            SystemErrors.require(countByCode(request.getPostCode(), id) == 0, "POST-409", "system.post.code.exists");
            post.setPostCode(request.getPostCode().trim());
        }
        if (request.getPostName() != null) {
            SystemErrors.requireText(request.getPostName(), "POST-400", "system.post.name.coderequired");
            SystemErrors.requireMaxLength(request.getPostName(), 100, "POST-400", "validation.postname.size");
            // 同一部门下岗位名不能重复 —— 换了部门也要按新部门判重
            SystemErrors.require(countByName(deptId, request.getPostName(), id) == 0,
                    "POST-409", "system.post.name.exists");
            post.setPostName(request.getPostName().trim());
        }
        if (request.getSort() != null) {
            post.setSort(request.getSort());
        }
        if (request.getStatus() != null) {
            SystemErrors.require(VALID_STATUS.contains(request.getStatus()),
                    "POST-400", "system.post.status.invalid");
            post.setStatus(request.getStatus());
        }
        post.setDeptId(deptId);
        // 部门可能变了，冗余组织列重算（新部门链上没有部门节点时 top_dept_id 会是 null，
        // 所以下面用显式 set 更新，不能靠 updateById —— 它默认跳过 null 字段）
        postRefresher.fill(post);

        baseMapper.update(null, new LambdaUpdateWrapper<SysmPost>()
                .eq(SysmPost::getId, id)
                .set(SysmPost::getDeptId, post.getDeptId())
                .set(SysmPost::getPositionId, post.getPositionId())
                .set(SysmPost::getPostCode, post.getPostCode())
                .set(SysmPost::getPostName, post.getPostName())
                .set(SysmPost::getSort, post.getSort())
                .set(SysmPost::getStatus, post.getStatus())
                .set(SysmPost::getCompanyId, post.getCompanyId())
                .set(SysmPost::getSubsidiaryId, post.getSubsidiaryId())
                .set(SysmPost::getTopDeptId, post.getTopDeptId()));
        return toResponse(post);
    }

    @Override
    @Transactional
    public SysmPostResponse deletePost(Long id) {
        SysmPost post = baseMapper.selectById(id);
        SystemErrors.require(post != null, "POST-404", "system.post.notfound");

        boolean hasUser = userPostMapper.exists(new LambdaQueryWrapper<SysmUserPost>()
                .eq(SysmUserPost::getPostId, id));
        SystemErrors.require(!hasUser, "POST-409", "system.post.has.user");

        boolean hasRole = postRoleMapper.exists(new LambdaQueryWrapper<SysmPostRole>()
                .eq(SysmPostRole::getPostId, id));
        SystemErrors.require(!hasRole, "POST-409", "system.post.has.role");

        baseMapper.deleteById(id);
        return toResponse(post);
    }

    @Override
    public SysmPost getPostById(Long id) {
        return id == null ? null : baseMapper.selectById(id);
    }

    @Override
    public Map<Long, String> getPostNameMap() {
        Map<Long, String> nameMap = new HashMap<>();
        for (SysmPost post : baseMapper.selectList(null)) {
            nameMap.put(post.getId(), post.getPostName());
        }
        return nameMap;
    }

    // ─────────────────────────── 导出 / 导入（docs/API.md §16.11.6 ~ §16.11.8） ───────────────────────────

    @Override
    public byte[] exportPosts() {
        // 导出顺序与列表一致：sort 升序
        List<SysmPost> posts = baseMapper.selectList(new LambdaQueryWrapper<SysmPost>()
                .orderByAsc(SysmPost::getSort)
                .orderByAsc(SysmPost::getId));
        // 岗位已绑定的角色编码（多个以逗号分隔），与导入模板的「角色编码」列对应
        Map<Long, String> roleCodesByPost = loadRoleCodesByPost(posts);

        List<List<Object>> rows = new ArrayList<>();
        rows.add(new ArrayList<>(ExcelSupport.POSTS.templateHeaders()));
        for (SysmPostResponse post : toResponses(posts)) {
            rows.add(List.of(
                    nullToEmpty(post.getDeptCode()),
                    nullToEmpty(post.getPostName()),
                    nullToEmpty(post.getPostCode()),
                    nullToEmpty(post.getPosCode()),
                    nullToEmpty(roleCodesByPost.get(post.getId())),
                    Integer.valueOf(post.getSort() == null ? 0 : post.getSort()),
                    statusLabel(post.getStatus())));
        }
        return ExcelSupport.POSTS.write(rows);
    }

    /**
     * 岗位已绑定的角色编码 —— 岗位 id → 「A,B」这样的逗号分隔串（没有角色时不出现在结果里）。
     */
    private Map<Long, String> loadRoleCodesByPost(List<SysmPost> posts) {
        List<Long> postIds = posts.stream().map(SysmPost::getId).filter(Objects::nonNull).toList();
        if (postIds.isEmpty()) {
            return Map.of();
        }
        List<SysmPostRole> relations = postRoleMapper.selectList(new LambdaQueryWrapper<SysmPostRole>()
                .in(SysmPostRole::getPostId, postIds)
                .orderByAsc(SysmPostRole::getId));
        if (relations.isEmpty()) {
            return Map.of();
        }
        List<Long> roleIds = relations.stream()
                .map(SysmPostRole::getRoleId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, String> codeById = new HashMap<>();
        if (!roleIds.isEmpty()) {
            for (SysmRole role : roleMapper.selectBatchIds(roleIds)) {
                if (role.getRoleCode() != null) {
                    codeById.put(role.getId(), role.getRoleCode());
                }
            }
        }
        Map<Long, List<String>> codesByPost = new LinkedHashMap<>();
        for (SysmPostRole relation : relations) {
            String code = codeById.get(relation.getRoleId());
            if (code != null) {
                codesByPost.computeIfAbsent(relation.getPostId(), k -> new ArrayList<>()).add(code);
            }
        }
        Map<Long, String> result = new HashMap<>();
        codesByPost.forEach((postId, codes) -> result.put(postId, String.join(ExcelSupport.CODE_SEPARATOR, codes)));
        return result;
    }

    @Override
    public byte[] getPostImportTemplate() {
        // 模板是 classpath 下的静态文件，直接读出来返回
        return ExcelSupport.POSTS.templateContent();
    }

    @Override
    @Transactional
    public SysmImportResult importPosts(MultipartFile file, boolean overwriteExisting) {
        SystemErrors.require(file != null && !file.isEmpty(),
                "POST-400", "system.post.import.file.required");
        String filename = file.getOriginalFilename();
        SystemErrors.require(filename != null && filename.toLowerCase(Locale.ROOT).endsWith(".xlsx"),
                "POST-400", "system.post.import.file.required");

        List<ExcelSupport.SheetRow> sheetRows;
        try (InputStream in = file.getInputStream()) {
            sheetRows = ExcelSupport.POSTS.read(in);
        } catch (IOException | ExcelRuntimeException e) {
            log.warn("解析岗位导入文件失败: {}", filename, e);
            throw SystemErrors.of("POST-400", "system.post.import.file.invalid");
        }
        SystemErrors.require(!sheetRows.isEmpty(), "POST-400", "system.post.import.file.invalid");
        // 表头不对就没法继续解析（列对不上），整份拒绝
        if (!ExcelSupport.POSTS.isTemplateHeader(sheetRows.get(0))) {
            throw SystemErrors.of("POST-400", headerErrorMessage());
        }

        ImportCounter counter = new ImportCounter();
        // 部门编码 → 部门 id；职务编码 → 职务；角色编码 → 角色
        Map<String, Long> deptIdByCode = deptService.getDeptIdByCodeMap();
        Map<String, SysmPosition> positionByCode = new HashMap<>();
        for (SysmPosition position : positionMapper.selectList(null)) {
            positionByCode.putIfAbsent(position.getPosCode(), position);
        }
        Map<String, SysmRole> roleByCode = new HashMap<>();
        for (SysmRole role : roleMapper.selectList(null)) {
            if (role.getRoleCode() != null) {
                roleByCode.putIfAbsent(role.getRoleCode(), role);
            }
        }

        // ── 1. 字段级校验 + 文件内编码重复
        List<ImportRow> rows = new ArrayList<>();
        Map<String, Integer> firstRowByCode = new LinkedHashMap<>();
        for (ExcelSupport.SheetRow sheetRow : sheetRows) {
            if (sheetRow.rowNumber() <= 1 || sheetRow.isBlank()) {
                continue;
            }
            ImportRow row = parseImportRow(sheetRow);
            if (!row.reasons().isEmpty()) {
                counter.fail(sheetRow.rowNumber(), row.postCode(), row.reasons());
                continue;
            }
            Integer firstRow = firstRowByCode.putIfAbsent(row.postCode(), sheetRow.rowNumber());
            if (firstRow != null) {
                counter.fail(sheetRow.rowNumber(), row.postCode(),
                        // 行号传 String：传 Integer 会被 MessageFormat 加千分位（1000 -> 1,000）
                        msg("system.post.import.err.duplicate", String.valueOf(firstRow)));
                continue;
            }
            rows.add(row);
        }

        // ── 2. 部门 / 职务 / 角色必须已存在，且同一部门下岗位名称不能撞（本批内也算）
        List<ImportRow> resolvedRows = new ArrayList<>();
        Map<String, Integer> firstRowByDeptName = new LinkedHashMap<>();
        for (ImportRow row : rows) {
            Long deptId = deptIdByCode.get(row.deptCode());
            if (deptId == null) {
                counter.fail(row.rowNumber(), row.postCode(),
                        msg("system.post.import.err.dept.notfound", row.deptCode()));
                continue;
            }
            SysmPosition position = positionByCode.get(row.posCode());
            if (position == null) {
                counter.fail(row.rowNumber(), row.postCode(),
                        msg("system.post.import.err.position.notfound", row.posCode()));
                continue;
            }
            // 角色列可以填多个编码，任何一个不认识就整行失败（不允许「部分绑定」）
            List<Long> roleIds = new ArrayList<>();
            String unknownRoleCode = null;
            for (String roleCode : row.roleCodes()) {
                SysmRole role = roleByCode.get(roleCode);
                if (role == null) {
                    unknownRoleCode = roleCode;
                    break;
                }
                roleIds.add(role.getId());
            }
            if (unknownRoleCode != null) {
                counter.fail(row.rowNumber(), row.postCode(),
                        msg("system.post.import.err.role.notfound", unknownRoleCode));
                continue;
            }
            Integer firstRow = firstRowByDeptName.putIfAbsent(deptNameKey(deptId, row.postName()),
                    row.rowNumber());
            if (firstRow != null) {
                counter.fail(row.rowNumber(), row.postCode(),
                        msg("system.post.import.err.name.duplicate", String.valueOf(firstRow)));
                continue;
            }
            resolvedRows.add(row.withRefs(deptId, position.getId(), roleIds));
        }

        // ── 3. 库里的岗位：编码 → 岗位；(部门 + 名称) → 岗位
        Map<String, SysmPost> existingByCode = new LinkedHashMap<>();
        Map<String, SysmPost> occupiedByDeptName = new HashMap<>();
        for (SysmPost post : baseMapper.selectList(null)) {
            existingByCode.putIfAbsent(post.getPostCode(), post);
            occupiedByDeptName.putIfAbsent(deptNameKey(post.getDeptId(), post.getPostName()), post);
        }

        // ── 4. 新建 / 覆盖 / 跳过
        for (ImportRow row : resolvedRows) {
            SysmPost occupy = occupiedByDeptName.get(deptNameKey(row.deptId(), row.postName()));
            // 同一个坑位被别人（另一个编码）占着 —— 不能插也不能改过去
            if (occupy != null && !occupy.getPostCode().equals(row.postCode())) {
                counter.fail(row.rowNumber(), row.postCode(), msg("system.post.import.err.name.exists"));
                continue;
            }
            SysmPost existing = existingByCode.get(row.postCode());
            if (existing == null) {
                SysmPost post = new SysmPost();
                post.setDeptId(row.deptId());
                post.setPositionId(row.positionId());
                post.setPostName(row.postName());
                post.setPostCode(row.postCode());
                post.setSort(row.sort());
                post.setStatus(row.status());
                postRefresher.fill(post);
                baseMapper.insert(post);
                existingByCode.put(row.postCode(), post);
                occupiedByDeptName.putIfAbsent(deptNameKey(post.getDeptId(), post.getPostName()), post);
                // 角色列填了才绑定 —— 留空表示这个岗位不挂角色
                if (!row.roleCodes().isEmpty()) {
                    replacePostRoles(post.getId(), row.roleIds());
                }
                counter.imported();
                continue;
            }
            if (!overwriteExisting) {
                counter.skipped();
                continue;
            }
            baseMapper.update(null, new LambdaUpdateWrapper<SysmPost>()
                    .eq(SysmPost::getId, existing.getId())
                    .set(SysmPost::getDeptId, row.deptId())
                    .set(SysmPost::getPositionId, row.positionId())
                    .set(SysmPost::getPostName, row.postName())
                    .set(SysmPost::getSort, row.sort())
                    .set(SysmPost::getStatus, row.status()));
            existing.setDeptId(row.deptId());
            existing.setPositionId(row.positionId());
            existing.setPostName(row.postName());
            // 覆盖模式下部门可能被改到别的分支 —— 冗余组织列跟着重算
            postRefresher.refreshPost(existing.getId());
            occupiedByDeptName.putIfAbsent(deptNameKey(row.deptId(), row.postName()), existing);
            // 覆盖模式下角色以文件为准（不填则保留原有绑定，避免误清空权限）
            if (!row.roleCodes().isEmpty()) {
                replacePostRoles(existing.getId(), row.roleIds());
            }
            counter.overwritten();
        }

        return counter.toResult();
    }

    /**
     * 用文件里的角色集合整体替换岗位的角色绑定 —— 导入视为「这个岗位现在的角色就是这些」。
     */
    private void replacePostRoles(Long postId, List<Long> roleIds) {
        postRoleMapper.delete(new LambdaQueryWrapper<SysmPostRole>()
                .eq(SysmPostRole::getPostId, postId));
        for (Long roleId : roleIds) {
            SysmPostRole relation = new SysmPostRole();
            relation.setPostId(postId);
            relation.setRoleId(roleId);
            postRoleMapper.insert(relation);
        }
        // 导入覆盖了岗位角色 —— 该岗位上的用户权限快照要重算
        snapshotService.refreshUsersOfPost(postId);
    }

    /**
     * 解析并校验一行 —— 字段级错误收集到 {@code reasons}，不抛异常。
     *
     * <p>部门 / 职务是否存在要等 {@code deptIdByCode} 查表，放到第二遍做。
     */
    private ImportRow parseImportRow(ExcelSupport.SheetRow sheetRow) {
        List<String> reasons = new ArrayList<>();
        String deptCode = sheetRow.cell(0).trim();
        String postName = sheetRow.cell(1).trim();
        String postCode = sheetRow.cell(2).trim();
        String posCode = sheetRow.cell(3).trim();
        // 角色编码可以是多个，逗号分隔；是否存在等第二遍查表再判
        List<String> roleCodes = ExcelSupport.splitCodes(sheetRow.cell(4));
        String sortText = sheetRow.cell(5);
        String statusText = sheetRow.cell(6);

        if (deptCode.isEmpty()) {
            reasons.add(msg("system.post.import.err.dept.required"));
        }
        if (postName.isEmpty()) {
            reasons.add(msg("system.post.import.err.name.required"));
        } else if (postName.length() > 100) {
            reasons.add(msg("validation.postname.size"));
        }
        if (postCode.isEmpty()) {
            reasons.add(msg("system.post.import.err.code.required"));
        } else if (postCode.length() > 50) {
            reasons.add(msg("validation.postcode.size"));
        }
        if (posCode.isEmpty()) {
            reasons.add(msg("system.post.import.err.position.required"));
        }

        Integer sort = parseInteger(sortText);
        if (sort == null) {
            if (!sortText.isBlank()) {
                reasons.add(msg("system.post.import.err.sort.invalid"));
            }
            sort = 0;
        }
        Integer status = parseStatus(statusText);
        if (status == null) {
            reasons.add(msg("system.post.import.err.status.invalid"));
            status = 1;
        }
        return new ImportRow(sheetRow.rowNumber(), deptCode, postName, postCode, posCode, roleCodes,
                sort, status, null, null, List.of(), reasons);
    }

    /**
     * 解析整数单元格 —— 空值返回 {@code null}；Excel 读出来的 {@code 3.0} 也认
     */
    private Integer parseInteger(String text) {
        String value = text == null ? "" : text.trim();
        if (value.isEmpty()) {
            return null;
        }
        try {
            return new java.math.BigDecimal(value).intValueExact();
        } catch (NumberFormatException | ArithmeticException e) {
            return null;
        }
    }

    /**
     * 解析状态列 —— 空值按「启用」；中文 / 英文 / 数字都认
     */
    private Integer parseStatus(String text) {
        String value = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) {
            return 1;
        }
        return switch (value) {
            case "1", "启用", "enabled", "enable", "true" -> 1;
            case "0", "停用", "disabled", "disable", "false" -> 0;
            default -> null;
        };
    }

    /**
     * 导出时状态列的中文文案
     */
    private String statusLabel(Integer status) {
        return status != null && status == 0 ? STATUS_DISABLED_LABEL : STATUS_ENABLED_LABEL;
    }

    /**
     * 「部门 + 岗位名称」的唯一键 —— 同一部门下岗位名不能重复
     */
    private String deptNameKey(Long deptId, String postName) {
        return deptId + "|" + postName;
    }

    /**
     * 表头不对时的提示 —— 文案里带上「应该是什么样」的列名。
     */
    private String headerErrorMessage() {
        String expected = ExcelSupport.POSTS.headerHint();
        Locale locale = LocaleZoneContext.getLocale();
        if (locale == null) {
            locale = Locale.getDefault();
        }
        return messageSource.getMessage("system.post.import.header.invalid",
                new Object[]{expected}, "表头不正确，应为：" + expected, locale);
    }

    /**
     * 取 i18n 文案 —— 行级错误原因直接进响应体，不走 errorMessage。
     */
    private String msg(String key, Object... args) {
        Locale locale = LocaleZoneContext.getLocale();
        if (locale == null) {
            locale = Locale.getDefault();
        }
        return messageSource.getMessage(key, args, key, locale);
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    /**
     * 拼查询条件 —— 分页与全量共用
     */
    private LambdaQueryWrapper<SysmPost> buildWrapper(String postName, String postCode, Long deptId,
                                                      Long positionId, Integer status) {
        LambdaQueryWrapper<SysmPost> wrapper = new LambdaQueryWrapper<>();
        if (postName != null && !postName.isBlank()) {
            wrapper.like(SysmPost::getPostName, postName.trim());
        }
        if (postCode != null && !postCode.isBlank()) {
            wrapper.like(SysmPost::getPostCode, postCode.trim());
        }
        if (deptId != null) {
            // 部门子树下的岗位也算命中
            Set<Long> deptIds = deptService.getDeptAndDescendantIds(deptId);
            wrapper.in(SysmPost::getDeptId, deptIds.isEmpty() ? List.of(deptId) : deptIds);
        }
        if (positionId != null) {
            wrapper.eq(SysmPost::getPositionId, positionId);
        }
        if (status != null) {
            wrapper.eq(SysmPost::getStatus, status);
        }
        return wrapper;
    }

    private void requireDeptExists(Long deptId) {
        SystemErrors.require(deptService.getDeptById(deptId) != null, "POST-400", "system.post.dept.notfound");
    }

    private void requirePositionExists(Long positionId) {
        SystemErrors.require(positionMapper.selectById(positionId) != null,
                "POST-400", "system.post.position.notfound");
    }

    /**
     * 岗位编码在租户内唯一
     */
    private long countByCode(String postCode, Long excludeId) {
        LambdaQueryWrapper<SysmPost> wrapper = new LambdaQueryWrapper<SysmPost>()
                .eq(SysmPost::getPostCode, postCode.trim());
        if (excludeId != null) {
            wrapper.ne(SysmPost::getId, excludeId);
        }
        return baseMapper.selectCount(wrapper);
    }

    /**
     * 同一部门下岗位名称唯一 —— 展示时「部门 / 岗位」不会撞名
     */
    private long countByName(Long deptId, String postName, Long excludeId) {
        LambdaQueryWrapper<SysmPost> wrapper = new LambdaQueryWrapper<SysmPost>()
                .eq(SysmPost::getDeptId, deptId)
                .eq(SysmPost::getPostName, postName.trim());
        if (excludeId != null) {
            wrapper.ne(SysmPost::getId, excludeId);
        }
        return baseMapper.selectCount(wrapper);
    }

    private List<SysmPostResponse> toResponses(List<SysmPost> posts) {
        if (posts.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, String> deptNameMap = deptService.getDeptNameMap();
        Map<Long, String> deptCodeMap = deptService.getDeptCodeMap();
        Map<Long, SysmPosition> positionMap = loadPositionMap(posts);
        List<SysmPostResponse> list = new ArrayList<>();
        for (SysmPost post : posts) {
            list.add(toResponse(post, deptNameMap, deptCodeMap, positionMap));
        }
        return list;
    }

    private SysmPostResponse toResponse(SysmPost post) {
        return toResponse(post, deptService.getDeptNameMap(), deptService.getDeptCodeMap(),
                loadPositionMap(List.of(post)));
    }

    private SysmPostResponse toResponse(SysmPost post, Map<Long, String> deptNameMap,
                                        Map<Long, String> deptCodeMap,
                                        Map<Long, SysmPosition> positionMap) {
        SysmPostResponse response = new SysmPostResponse();
        BeanUtils.copyProperties(post, response);
        response.setDeptName(post.getDeptId() == null ? "-" : deptNameMap.getOrDefault(post.getDeptId(), "-"));
        response.setDeptCode(post.getDeptId() == null ? "" : deptCodeMap.getOrDefault(post.getDeptId(), ""));
        SysmPosition position = positionMap.get(post.getPositionId());
        if (position == null) {
            response.setPosName("-");
            response.setPosCode("-");
        } else {
            response.setPosName(position.getPosName());
            response.setPosCode(position.getPosCode());
        }
        return response;
    }

    /**
     * 职务字典一次查完，避免逐行 N+1
     */
    private Map<Long, SysmPosition> loadPositionMap(List<SysmPost> posts) {
        List<Long> positionIds = posts.stream()
                .map(SysmPost::getPositionId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (positionIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, SysmPosition> map = new HashMap<>();
        for (SysmPosition position : positionMapper.selectBatchIds(positionIds)) {
            map.put(position.getId(), position);
        }
        return map;
    }

    /**
     * 列表的「在职人数」：只统计 status = 1 的任职记录
     */
    private void fillUserCount(List<SysmPostResponse> list) {
        if (list.isEmpty()) {
            return;
        }
        List<Long> postIds = list.stream().map(SysmPostResponse::getId).toList();
        List<SysmUserPost> relations = userPostMapper.selectList(new LambdaQueryWrapper<SysmUserPost>()
                .in(SysmUserPost::getPostId, postIds)
                .eq(SysmUserPost::getStatus, 1));
        Map<Long, Long> countByPost = new LinkedHashMap<>();
        for (SysmUserPost relation : relations) {
            countByPost.merge(relation.getPostId(), 1L, Long::sum);
        }
        for (SysmPostResponse response : list) {
            response.setUserCount(countByPost.getOrDefault(response.getId(), 0L));
        }
    }

    /**
     * 导入行 —— {@code deptId} / {@code positionId} / {@code roleIds} 在第二遍解析出来后才填上
     */
    private record ImportRow(int rowNumber, String deptCode, String postName, String postCode,
                             String posCode, List<String> roleCodes, int sort, int status,
                             Long deptId, Long positionId, List<Long> roleIds, List<String> reasons) {

        ImportRow withRefs(Long deptId, Long positionId, List<Long> roleIds) {
            return new ImportRow(rowNumber, deptCode, postName, postCode, posCode, roleCodes, sort, status,
                    deptId, positionId, roleIds, reasons);
        }
    }
}
