package com.objectstorage.storage;

import java.io.InputStream;

/**
 * Segregated storage port for single-object streaming operations (no AWS SDK types exposed).
 *
 * Implementations MUST NOT be invoked while holding an open database transaction or JDBC connection.
 */
public interface ObjectStoragePort {

    StorageResult<PutReceipt> putObject(String objectKey,
                                        InputStream content,
                                        long exactContentLength,
                                        String contentType,
                                        String expectedSha256Base64);

    StorageResult<ObjectStreamHandle> getObject(String objectKey);

    StorageResult<ObjectMetadata> headObject(String objectKey);

    StorageResult<PutReceipt> copyObject(String sourceKey, String destinationKey);

    StorageResult<Void> deleteObject(String objectKey);
}
