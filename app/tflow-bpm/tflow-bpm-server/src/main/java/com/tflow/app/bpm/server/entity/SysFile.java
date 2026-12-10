package com.tflow.app.bpm.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * 附件元数据（{@code bpm_file}）。
 *
 * <p>对象体在对象存储（RustFS / MinIO / OSS）里，这里只放元数据和业务归属。
 * 查询全部走这张表，不回查引擎、不回查存储服务。
 *
 * <p>状态机：上传即 {@link #STATUS_TEMPORARY}，审批提交时绑定业务置
 * {@link #STATUS_BOUND}；临时的超时未绑定会被清理。
 */
@Data
@TableName("bpm_file")
public class SysFile {

    /** 临时：已上传但还没绑定业务 */
    public static final int STATUS_TEMPORARY = 0;

    /** 已绑定业务 */
    public static final int STATUS_BOUND = 1;

    /** 业务类型：审批任务附件（biz_id = bpm_ru_task.id） */
    public static final String BIZ_TASK = "task";

    /** 业务类型：流程级附件（biz_id = bpm_ru_flow_instance.id） */
    public static final String BIZ_INSTANCE = "instance";

    /** 业务类型：审批意见富文本里的内嵌图（不参与业务绑定） */
    public static final String BIZ_RICH_TEXT = "rich_text";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属租户 id，插入时按当前租户上下文自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 对象 key：{tenantId}/{yyyyMM}/{uuid}.{ext} */
    private String fileKey;

    /** 原始文件名，仅展示 / 下载还原 */
    private String originalName;

    /** 小写扩展名，不含点 */
    private String ext;

    /** MIME 类型 */
    private String contentType;

    /** 字节数 */
    private Long size;

    /** 内容摘要，秒传 / 去重预留 */
    private String sha256;

    /** 介质：local / s3 */
    private String storageType;

    /** 桶名 */
    private String bucket;

    /** 0 临时 / 1 已绑定 */
    private Integer status;

    /** 业务类型，见 {@link #BIZ_TASK} 等常量 */
    private String bizType;

    /** 业务主键 */
    private Long bizId;

    /** 上传人 id */
    private Long uploaderId;

    /** 上传人登录名 */
    private String uploaderName;

    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Date updateTime;
}
