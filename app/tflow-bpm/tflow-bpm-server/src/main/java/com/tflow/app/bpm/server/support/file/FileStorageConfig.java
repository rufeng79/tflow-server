package com.tflow.app.bpm.server.support.file;

import com.tflow.app.bpm.server.config.FileStorageProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Path;

/**
 * 按 {@code bpm.file.storage} 装配一种存储实现。
 *
 * <p>开发默认 local；联调 / 生产配成 s3（RustFS、MinIO、OSS 都是 s3）。
 */
@Configuration
@EnableConfigurationProperties(FileStorageProperties.class)
public class FileStorageConfig {

    @Bean
    @ConditionalOnProperty(prefix = "bpm.file", name = "storage", havingValue = "s3")
    public FileStorage s3FileStorage(FileStorageProperties properties) {
        return new S3FileStorage(properties.getS3());
    }

    @Bean
    @ConditionalOnProperty(prefix = "bpm.file", name = "storage", havingValue = "local", matchIfMissing = true)
    public FileStorage localFileStorage(FileStorageProperties properties) {
        return new LocalFileStorage(Path.of(properties.getLocal().getRoot()));
    }
}
