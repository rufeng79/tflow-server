package com.tflow.app.bpm.server.service;

import com.tflow.app.bpm.server.dto.FileInfo;
import com.tflow.app.bpm.server.entity.SysFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 附件服务：上传、下载、绑定业务、清理。
 *
 * <p>两段式：先 {@link #upload} 拿到 id（临时态），业务提交时 {@link #bindToTask}
 * 把 id 绑到业务记录上。审批接口只传 id，不传字节。
 */
public interface FileService {

    /**
     * 上传附件，返回临时态附件信息
     */
    FileInfo upload(MultipartFile file);

    /**
     * 按 id 取元数据，同时做可见性校验
     *
     * <p>临时态只有上传人可见；已绑定同租户内可见。
     */
    SysFile load(Long id);

    /**
     * 按 id 取附件信息（对外结构）
     */
    FileInfo get(Long id);

    /**
     * 打开对象流，调用方负责关闭
     */
    InputStream openStream(SysFile file);

    /**
     * 删除（仅限本人上传且未绑定的临时附件）
     */
    void delete(Long id);

    /**
     * 把一批临时附件绑到审批任务上（审批提交时调用，与审批同事务）
     *
     * @param fileIds 附件 id；为空直接返回
     * @param taskId  {@code bpm_ru_task.id}
     */
    void bindToTask(List<Long> fileIds, Long taskId);

    /**
     * 把一批临时附件绑到流程实例上（发起流程时调用，与发起同事务）
     *
     * @param fileIds    附件 id；为空直接返回
     * @param instanceId {@code bpm_ru_flow_instance.id}
     */
    void bindToInstance(List<Long> fileIds, Long instanceId);

    /**
     * 按 id 批量取已绑定的附件（返回顺序不保证，调用方按需要排序）
     */
    List<SysFile> listByIds(Collection<Long> ids);

    /**
     * 按业务批量查附件，key 为 biz_id
     */
    Map<Long, List<FileInfo>> listByBiz(String bizType, List<Long> bizIds);

    /**
     * 按业务批量查已绑定的附件实体（不分组，按附件 id 正序）
     *
     * <p>给「按流程实例聚合附件」这类需要知道归属的场景用；
     * 只返回 {@code status=1} 的记录，临时态附件不参与。
     */
    List<SysFile> listBound(String bizType, Collection<Long> bizIds);

    /**
     * 清理超时未绑定的临时附件（含对象体）
     *
     * @return 清理条数
     */
    int cleanExpiredTemporary();
}
