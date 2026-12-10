package com.tflow.app.bpm.server.support.file;

import com.tflow.web.exception.BizException;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 本地磁盘存储（开发环境用）。
 *
 * <p>对象落在 {@code bpm.file.local.root} 下，key 直接当相对路径，
 * 但落盘前仍做一次规范化校验，防止库里出现 {@code ../} 造成越权读写。
 */
@Slf4j
public class LocalFileStorage implements FileStorage {

    private final Path root;

    public LocalFileStorage(Path root) {
        this.root = root.toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.root);
        } catch (IOException e) {
            throw new IllegalStateException("无法创建本地文件目录：" + this.root, e);
        }
    }

    @Override
    public String type() {
        return "local";
    }

    @Override
    public void put(String key, Path source, String contentType) {
        Path target = resolve(key);
        try {
            Files.createDirectories(target.getParent());
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log.error("本地存储写入失败 key={}", key, e);
            throw new BizException("FILE-500", "bpm.error.file.save.failed");
        }
    }

    @Override
    public InputStream get(String key) {
        Path target = resolve(key);
        try {
            return Files.newInputStream(target);
        } catch (IOException e) {
            throw new BizException("FILE-404", "bpm.error.file.not.found");
        }
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException e) {
            log.warn("本地存储删除失败 key={}：{}", key, e.getMessage());
        }
    }

    private Path resolve(String key) {
        Path target = root.resolve(key).normalize();
        if (!target.startsWith(root)) {
            throw new BizException("FILE-400", "bpm.error.illegal.file.path");
        }
        return target;
    }
}
