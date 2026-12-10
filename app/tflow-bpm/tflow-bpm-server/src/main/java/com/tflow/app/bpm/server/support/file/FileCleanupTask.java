package com.tflow.app.bpm.server.support.file;

import com.tflow.app.bpm.server.service.FileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 临时附件清理。
 *
 * <p>上传了但没提交审批的附件会一直挂在临时态，这里按
 * {@code bpm.file.temp-retention-hours}（默认 24 小时）定期清掉，
 * 连同对象体一起删。
 *
 * <p>注意：清理是跨租户的，走的是绕过租户拦截器的 Mapper 方法 ——
 * 定时线程里没有租户上下文。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FileCleanupTask {

    private final FileService fileService;

    @Scheduled(cron = "${bpm.file.cleanup-cron:0 30 3 * * ?}")
    public void cleanExpiredTemporary() {
        try {
            int count = fileService.cleanExpiredTemporary();
            if (count > 0) {
                log.info("临时附件清理完成，共 {} 个", count);
            }
        } catch (Exception e) {
            // 定时任务不能把异常抛出去，否则后续调度会被取消
            log.warn("临时附件清理失败：{}", e.getMessage(), e);
        }
    }
}
