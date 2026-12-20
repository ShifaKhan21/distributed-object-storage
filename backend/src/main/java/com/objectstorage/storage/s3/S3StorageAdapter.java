package com.objectstorage.storage.s3;

import com.objectstorage.storage.ObjectMetadata;
import com.objectstorage.storage.ObjectStoragePort;
import com.objectstorage.storage.ObjectStreamHandle;
import com.objectstorage.storage.PutReceipt;
import com.objectstorage.storage.StorageResult;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.ChecksumAlgorithm;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.CopyObjectResponse;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;

import java.io.InputStream;
import java.util.Objects;

/**
 * AWS SDK v2 S3-compatible implementation of {@link ObjectStoragePort}.
 *
 * Preserves Stage 0 SeaweedFS 4.58 compatibility findings:
 * - Never combines {@code checksumAlgorithm(SHA256)} and {@code checksumSHA256(...)} together.
 * - Uses streaming {@code RequestBody.fromInputStream} and {@link ObjectStreamHandle}.
 * - Translates all failures strictly via {@link S3ErrorClassifier} (RD-05).
 */
public class S3StorageAdapter implements ObjectStoragePort {

    private final S3Client s3Client;
    private final String bucket;

    public S3StorageAdapter(S3Client s3Client, String bucket) {
        this.s3Client = Objects.requireNonNull(s3Client, "s3Client must not be null");
        if (bucket == null || bucket.isBlank()) {
            throw new IllegalArgumentException("bucket must not be blank");
        }
        this.bucket = bucket;
    }

    @Override
    public StorageResult<PutReceipt> putObject(String objectKey,
                                               InputStream content,
                                               long exactContentLength,
                                               String contentType,
                                               String expectedSha256Base64) {
        Objects.requireNonNull(objectKey, "objectKey must not be null");
        Objects.requireNonNull(content, "content must not be null");
        if (exactContentLength <= 0L) {
            throw new IllegalArgumentException("exactContentLength must be positive");
        }

        try {
            PutObjectRequest.Builder builder = PutObjectRequest.builder()
                    .bucket(bucket)
                    .key(objectKey)
                    .contentLength(exactContentLength);
            if (contentType != null && !contentType.isBlank()) {
                builder.contentType(contentType);
            }
            if (expectedSha256Base64 != null && !expectedSha256Base64.isBlank()) {
                // Stage 0 verified: send checksumSHA256 ALONE (never combined with checksumAlgorithm).
                builder.checksumSHA256(expectedSha256Base64);
            } else {
                builder.checksumAlgorithm(ChecksumAlgorithm.SHA256);
            }

            PutObjectResponse response = s3Client.putObject(
                    builder.build(),
                    RequestBody.fromInputStream(content, exactContentLength));
            return StorageResult.success(new PutReceipt(response.eTag(), response.checksumSHA256()));
        } catch (RuntimeException ex) {
            return S3ErrorClassifier.classify(ex, S3ErrorClassifier.Operation.PUT);
        }
    }

    @Override
    public StorageResult<ObjectStreamHandle> getObject(String objectKey) {
        Objects.requireNonNull(objectKey, "objectKey must not be null");
        try {
            ResponseInputStream<GetObjectResponse> stream = s3Client.getObject(
                    GetObjectRequest.builder()
                            .bucket(bucket)
                            .key(objectKey)
                            .build());
            GetObjectResponse resp = stream.response();
            long size = resp.contentLength() != null ? resp.contentLength() : -1L;
            ObjectMetadata metadata = new ObjectMetadata(
                    size, resp.eTag(), resp.checksumSHA256(), resp.contentType());
            return StorageResult.success(new ObjectStreamHandle(stream, metadata));
        } catch (RuntimeException ex) {
            return S3ErrorClassifier.classify(ex, S3ErrorClassifier.Operation.GET);
        }
    }

    @Override
    public StorageResult<ObjectMetadata> headObject(String objectKey) {
        Objects.requireNonNull(objectKey, "objectKey must not be null");
        try {
            HeadObjectResponse resp = s3Client.headObject(
                    HeadObjectRequest.builder()
                            .bucket(bucket)
                            .key(objectKey)
                            .build());
            long size = resp.contentLength() != null ? resp.contentLength() : -1L;
            return StorageResult.success(new ObjectMetadata(
                    size, resp.eTag(), resp.checksumSHA256(), resp.contentType()));
        } catch (RuntimeException ex) {
            return S3ErrorClassifier.classify(ex, S3ErrorClassifier.Operation.HEAD);
        }
    }

    @Override
    public StorageResult<PutReceipt> copyObject(String sourceKey, String destinationKey) {
        Objects.requireNonNull(sourceKey, "sourceKey must not be null");
        Objects.requireNonNull(destinationKey, "destinationKey must not be null");
        try {
            CopyObjectResponse resp = s3Client.copyObject(
                    CopyObjectRequest.builder()
                            .sourceBucket(bucket)
                            .sourceKey(sourceKey)
                            .destinationBucket(bucket)
                            .destinationKey(destinationKey)
                            .build());
            String etag = resp.copyObjectResult() != null ? resp.copyObjectResult().eTag() : null;
            String sha256 = resp.copyObjectResult() != null ? resp.copyObjectResult().checksumSHA256() : null;
            return StorageResult.success(new PutReceipt(etag, sha256));
        } catch (RuntimeException ex) {
            return S3ErrorClassifier.classify(ex, S3ErrorClassifier.Operation.COPY);
        }
    }

    @Override
    public StorageResult<Void> deleteObject(String objectKey) {
        Objects.requireNonNull(objectKey, "objectKey must not be null");
        try {
            s3Client.deleteObject(
                    DeleteObjectRequest.builder()
                            .bucket(bucket)
                            .key(objectKey)
                            .build());
            return StorageResult.success(null);
        } catch (RuntimeException ex) {
            return S3ErrorClassifier.classify(ex, S3ErrorClassifier.Operation.DELETE);
        }
    }
}
