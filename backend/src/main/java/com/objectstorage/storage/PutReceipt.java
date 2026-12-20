package com.objectstorage.storage;

/**
 * Confirmation receipt returned after a successful object put or copy.
 * Note: S3 ETags are opaque provider strings and must never be treated as whole-file SHA-256 digests.
 */
public record PutReceipt(
        String etag,
        String sha256Base64
) {
}
