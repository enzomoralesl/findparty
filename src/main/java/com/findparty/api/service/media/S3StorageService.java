package com.findparty.api.service.media;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.function.Consumer;

import jakarta.annotation.PreDestroy;

import com.findparty.api.config.AppProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;

/** Storage S3 compatível (AWS S3, Cloudflare R2, MinIO). Upload direto do cliente via URL pré-assinada. */
@Service
@ConditionalOnProperty(name = "app.storage.type", havingValue = "s3")
public class S3StorageService implements StorageService {

    private final AppProperties props;
    private final AppProperties.S3 s3;
    private final S3Presigner presigner;
    private final S3Client client;
    private final Clock clock;

    public S3StorageService(AppProperties props, Clock clock) {
        this.props = props;
        this.s3 = props.storage().s3();
        this.clock = clock;
        var credentials = StaticCredentialsProvider.create(
                AwsBasicCredentials.create(String.valueOf(s3.accessKey()), String.valueOf(s3.secretKey())));
        var region = Region.of(s3.region());
        var pathStyle = S3Configuration.builder().pathStyleAccessEnabled(StringUtils.hasText(s3.endpoint())).build();

        var presignerBuilder = S3Presigner.builder().region(region).credentialsProvider(credentials)
                .serviceConfiguration(pathStyle);
        var clientBuilder = S3Client.builder().region(region).credentialsProvider(credentials)
                .serviceConfiguration(pathStyle);
        if (StringUtils.hasText(s3.endpoint())) {
            presignerBuilder.endpointOverride(URI.create(s3.endpoint()));
            clientBuilder.endpointOverride(URI.create(s3.endpoint()));
        }
        this.presigner = presignerBuilder.build();
        this.client = clientBuilder.build();
    }

    @Override
    public PresignedUpload presignUpload(String key, String contentType, long sizeBytes) {
        PutObjectRequest put = PutObjectRequest.builder()
                .bucket(s3.bucket())
                .key(key)
                .contentType(contentType)
                .contentLength(sizeBytes)
                .build();
        PresignedPutObjectRequest presigned = presigner.presignPutObject(b -> b
                .signatureDuration(props.storage().uploadUrlTtl())
                .putObjectRequest(put));
        Instant expiresAt = clock.instant().plus(props.storage().uploadUrlTtl());
        return new PresignedUpload(presigned.url().toString(), "PUT", Map.of("Content-Type", contentType), expiresAt);
    }

    @Override
    public String publicUrl(String key) {
        return s3.publicBaseUrl() + "/" + key;
    }

    @Override
    public boolean exists(String key) {
        try {
            client.headObject(HeadObjectRequest.builder().bucket(s3.bucket()).key(key).build());
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        } catch (software.amazon.awssdk.services.s3.model.S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw e;
        }
    }

    @Override
    public void forEachObjectOlderThan(Instant cutoff, Consumer<String> keyConsumer) {
        ListObjectsV2Request request = ListObjectsV2Request.builder()
                .bucket(s3.bucket())
                .prefix(PUBLIC_PREFIX)
                .build();
        client.listObjectsV2Paginator(request).contents().stream()
                .filter(o -> o.lastModified() != null && o.lastModified().isBefore(cutoff))
                .map(S3Object::key)
                .forEach(keyConsumer);
    }

    @Override
    public void delete(String key) {
        client.deleteObject(DeleteObjectRequest.builder().bucket(s3.bucket()).key(key).build());
    }

    @PreDestroy
    void close() {
        presigner.close();
        client.close();
    }
}
