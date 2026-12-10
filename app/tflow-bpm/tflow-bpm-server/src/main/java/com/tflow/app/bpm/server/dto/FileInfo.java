package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.Date;

/**
 * 附件信息 —— 上传接口的返回值，也是附件列表的元素。
 */
@Data
public class FileInfo {

    /** 附件 id，审批提交时作为 attachmentIds 回传 */
    private Long id;

    /** 原始文件名 */
    private String name;

    /** 字节数 */
    private Long size;

    /** MIME 类型 */
    private String contentType;

    /** 扩展名（小写，不含点） */
    private String ext;

    /**
     * 下载地址（相对路径，前端按网关前缀补全）
     */
    private String url;

    private String uploaderName;

    private Date createTime;
}
