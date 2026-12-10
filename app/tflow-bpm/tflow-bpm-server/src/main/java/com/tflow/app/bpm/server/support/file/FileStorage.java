package com.tflow.app.bpm.server.support.file;

import java.io.InputStream;
import java.nio.file.Path;

/**
 * 对象存储抽象。
 *
 * <p>实现只负责「字节 ↔ key」，不感知租户、业务归属和权限 —— 这些在
 * {@code FileService} 里做。换上 MinIO / OSS / Supabase 只换实现，业务代码不动。
 */
public interface FileStorage {

    /**
     * 介质标识，落库到 {@code bpm_file.storage_type}
     */
    String type();

    /**
     * 写入对象
     *
     * @param key         对象 key（由 FileService 生成，已含租户前缀）
     * @param source      本地临时文件（用文件而非流：S3 SDK 重试需要可重放的请求体）
     * @param contentType MIME 类型
     */
    void put(String key, Path source, String contentType);

    /**
     * 读取对象，调用方负责关闭流
     */
    InputStream get(String key);

    /**
     * 删除对象；不存在视为成功
     */
    void delete(String key);
}
