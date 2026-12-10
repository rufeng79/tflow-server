package com.tflow.app.bpm.server.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * 附件存储配置，绑定 {@code bpm.file.*}。
 *
 * <pre>
 * bpm:
 *   file:
 *     storage: s3                 # local / s3
 *     max-size: 20971520          # 单文件上限（字节）
 *     allowed-extensions: [pdf, docx, png]
 *     local:
 *       root: ./data/files
 *     s3:
 *       endpoint: http://127.0.0.1:9000
 *       access-key: xxx
 *       secret-key: xxx
 *       bucket: bpm-attachment
 *       region: us-east-1
 *       path-style: true
 * </pre>
 *
 * <p>S3 实现同时适配 RustFS / MinIO / 阿里云 OSS / 腾讯云 COS，
 * 差异只在 {@code endpoint} 与 {@code path-style}。
 */
@ConfigurationProperties("bpm.file")
@Validated
@Data
public class FileStorageProperties {

    /** 存储介质：local（本地磁盘，开发用）/ s3（S3 协议对象存储） */
    private String storage = "local";

    /** 单文件大小上限（字节），默认 20MB */
    private long maxSize = 20L * 1024 * 1024;

    /** 允许的扩展名（小写，不含点）；为空表示不限制 —— 生产不要为空 */
    private List<String> allowedExtensions = List.of(
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
            "png", "jpg", "jpeg", "gif", "bmp", "webp",
            "txt", "csv", "zip", "rar", "7z");

    /** 临时附件保留时长（小时），超时未绑定业务即清理 */
    private int tempRetentionHours = 24;

    private Local local = new Local();

    private S3 s3 = new S3();

    @Data
    public static class Local {

        /** 本地存储根目录 */
        private String root = "./data/files";
    }

    @Data
    public static class S3 {

        /** 服务地址，如 http://127.0.0.1:9000（RustFS / MinIO）或 https://oss-cn-hangzhou.aliyuncs.com */
        private String endpoint;

        private String accessKey;

        private String secretKey;

        /** 桶名 */
        private String bucket = "bpm";

        /** 区域；RustFS / MinIO 不校验，但签名必须有值，随便填一个合法值 */
        private String region = "us-east-1";

        /** 路径风格访问。用 IP / localhost 访问时必须为 true */
        private boolean pathStyle = true;
    }
}
