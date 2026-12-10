package com.tflow.app.bpm.server.controller;

import com.tflow.app.bpm.server.dto.FileInfo;
import com.tflow.app.bpm.server.entity.SysFile;
import com.tflow.app.bpm.server.service.FileService;
import com.tflow.function.common.struct.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 附件接口。
 *
 * <p>上传与审批解耦：先 POST 拿到附件 id，审批提交时再把 id 放进
 * {@code ApprovalParams.attachmentIds}。审批接口本身不接收文件字节。
 */
@RestController
@RequestMapping("/api/bpm-server/files")
@RequiredArgsConstructor
public class FileController {

    private final FileService fileService;

    /**
     * §14.1 上传附件（临时态，未绑定业务）
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('bpm:api:file:upload')")
    public Result<FileInfo> upload(@RequestPart("file") MultipartFile file) {
        return Result.ok(fileService.upload(file));
    }

    /**
     * §14.2 查询附件元数据
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('bpm:api:file:view')")
    public Result<FileInfo> get(@PathVariable Long id) {
        return Result.ok(fileService.get(id));
    }

    /**
     * §14.3 下载 / 预览附件内容
     *
     * <p>{@code inline=true} 时按内联返回（富文本里的图片直接渲染），默认走下载。
     * 文件名用 RFC 5987 编码，中文名不会乱码。
     */
    @GetMapping("/{id}/content")
    @PreAuthorize("hasAuthority('bpm:api:file:view')")
    public ResponseEntity<Resource> content(@PathVariable Long id,
                                            @RequestParam(defaultValue = "false") boolean inline) {
        SysFile file = fileService.load(id);
        InputStreamResource resource = new InputStreamResource(fileService.openStream(file));
        MediaType mediaType = MediaType.APPLICATION_OCTET_STREAM;
        if (StringUtils.hasText(file.getContentType())) {
            try {
                mediaType = MediaType.parseMediaType(file.getContentType());
            } catch (Exception ignored) {
                // 库里存的历史脏值，降级成 octet-stream
            }
        }
        ContentDisposition disposition = (inline
                ? ContentDisposition.inline()
                : ContentDisposition.attachment())
                .filename(file.getOriginalName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(mediaType)
                .contentLength(file.getSize())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(resource);
    }

    /**
     * §14.4 删除临时附件（已绑定的不能删）
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('bpm:api:file:delete')")
    public Result<Void> delete(@PathVariable Long id) {
        fileService.delete(id);
        return Result.ok();
    }

    /**
     * §14.5 按业务批量查附件
     *
     * <p>待办 / 已办详情页用：{@code bizType=task&bizIds=1,2,3} 一次拿全，
     * 返回按 biz_id 分组的列表。
     */
    @GetMapping
    @PreAuthorize("hasAuthority('bpm:api:file:view')")
    public Result<Map<Long, List<FileInfo>>> listByBiz(@RequestParam String bizType,
                                                       @RequestParam List<Long> bizIds) {
        return Result.ok(fileService.listByBiz(bizType, bizIds));
    }
}
