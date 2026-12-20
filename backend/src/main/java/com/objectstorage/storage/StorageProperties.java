package com.objectstorage.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;
import java.util.List;

/**
 * Explicit S3-compatible object storage configuration with separate internal and browser-reachable
 * endpoints and explicit direct-transfer feature flags.
 * Never falls back to implicit AWS cloud credentials or real AWS endpoints.
 */
@ConfigurationProperties(prefix = "storage.s3")
public record StorageProperties(
        boolean enabled,
        URI endpoint,
        URI publicEndpoint,
        String region,
        String bucket,
        String accessKey,
        String secretKey,
        boolean pathStyleAccess,
        boolean directDownloadsEnabled,
        boolean directUploadsEnabled,
        boolean autoConfigureCors,
        List<String> corsAllowedOrigins,
        Duration connectTimeout,
        Duration socketTimeout,
        Duration apiCallAttemptTimeout,
        Duration apiCallTimeout,
        int maxRetries
) {
    public StorageProperties {
        if (publicEndpoint == null) {
            publicEndpoint = endpoint;
        }
        if (corsAllowedOrigins == null) {
            corsAllowedOrigins = List.of();
        }
        if (connectTimeout == null) {
            connectTimeout = Duration.ofSeconds(5);
        }
        if (socketTimeout == null) {
            socketTimeout = Duration.ofSeconds(30);
        }
        if (apiCallAttemptTimeout == null) {
            apiCallAttemptTimeout = Duration.ofSeconds(60);
        }
        if (apiCallTimeout == null) {
            apiCallTimeout = Duration.ofSeconds(120);
        }
        if (maxRetries < 0 || maxRetries > 5) {
            maxRetries = 2;
        }
    }

    public URI effectivePublicEndpoint() {
        return publicEndpoint != null ? publicEndpoint : endpoint;
    }

    @Override
    public String toString() {
        return "StorageProperties{enabled=" + enabled
                + ", endpoint=" + endpoint
                + ", publicEndpoint=" + effectivePublicEndpoint()
                + ", region='" + region + '\''
                + ", bucket='" + bucket + '\''
                + ", pathStyleAccess=" + pathStyleAccess
                + ", directDownloadsEnabled=" + directDownloadsEnabled
                + ", directUploadsEnabled=" + directUploadsEnabled
                + ", accessKey=[REDACTED], secretKey=[REDACTED]}";
    }
}
