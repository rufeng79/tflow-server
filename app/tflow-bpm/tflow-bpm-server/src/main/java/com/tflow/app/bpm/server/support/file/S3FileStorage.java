package com.tflow.app.bpm.server.support.file;

import com.tflow.app.bpm.server.config.FileStorageProperties;
import com.tflow.web.exception.BizException;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import org.springframework.util.StringUtils;

import java.io.InputStream;
import java.net.URI;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * S3 协议对象存储（RustFS / MinIO / 阿里云 OSS / 腾讯云 COS 通用）。
 *
 * <p>两个关键参数：
 * <ul>
 *   <li>{@code endpoint}：服务地址，如 {@code http://127.0.0.1:9000}</li>
 *   <li>{@code path-style}：用 IP / localhost 访问必须开，否则 SDK 会拼成
 *       {@code bucket.127.0.0.1} 这种域名直接失败</li>
 * </ul>
 *
 * <p>桶不存在时首次写入前自动创建一次（开发便利），失败只告警不阻断启动。
 */
@Slf4j
public class S3FileStorage implements FileStorage {

    private final S3Client client;
    private final String bucket;
    private final AtomicBoolean bucketChecked = new AtomicBoolean(false);

    public S3FileStorage(FileStorageProperties.S3 properties) {
        this.bucket = properties.getBucket();
        S3ClientBuilder builder = S3Client.builder()
                .region(Region.of(properties.getRegion()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(properties.getAccessKey(), properties.getSecretKey())))
                .forcePathStyle(properties.isPathStyle());
        if (StringUtils.hasText(properties.getEndpoint())) {
            builder.endpointOverride(URI.create(properties.getEndpoint()));
        }
        this.client = builder.build();
        log.info("附件存储：S3 endpoint={} bucket={} pathStyle={}",
                properties.getEndpoint(), properties.getBucket(), properties.isPathStyle());
    }

    @Override
    public String type() {
        return "s3";
    }

    @Override
    public void put(String key, Path source, String contentType) {
        ensureBucket();
        try {
            client.putObject(PutObjectRequest.builder()
                    .bucket(bucket)
                    .key(key)
                    .contentType(contentType)
                    .build(), RequestBody.fromFile(source));
        } catch (S3Exception e) {
            log.error("对象存储写入失败 bucket={} key={} status={}", bucket, key, e.statusCode(), e);
            throw new BizException("FILE-500", "bpm.error.file.save.failed");
        }
    }

    @Override
    public InputStream get(String key) {
        try {
            return client.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build());
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                throw new BizException("FILE-404", "bpm.error.file.not.found");
            }
            log.error("对象存储读取失败 bucket={} key={} status={}", bucket, key, e.statusCode(), e);
            throw new BizException("FILE-500", "bpm.error.file.read.failed");
        }
    }

    @Override
    public void delete(String key) {
        try {
            client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
        } catch (S3Exception e) {
            log.warn("对象存储删除失败 bucket={} key={}：{}", bucket, key, e.getMessage());
        }
    }

    /**
     * 首次写入前确认桶存在；不存在就建一个。只尝试一次，失败后交给真实写入报错。
     */
    private void ensureBucket() {
        if (!bucketChecked.compareAndSet(false, true)) {
            return;
        }
        try {
            client.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
            return;
        } catch (S3Exception e) {
            if (e.statusCode() != 404) {
                log.warn("无法访问桶 {}（{}），写入时再重试", bucket, e.statusCode());
                return;
            }
        }
        try {
            client.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
            log.info("对象存储桶 {} 不存在，已自动创建", bucket);
        } catch (Exception e) {
            log.warn("自动创建桶 {} 失败：{}", bucket, e.getMessage());
        }
    }

    /**
     * 容器关闭时释放连接池
     */
    public void close() {
        client.close();
    }
}
