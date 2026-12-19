package com.objectstorage.identity;

import java.time.Instant;
import java.util.UUID;

/**
 * Immutable cross-module summary of a newly persisted user account.
 * Never exposes {@link UserEntity} or password hash material outside {@code identity}.
 */
public record RegisteredUser(
        UUID userId,
        String email,
        String accountStatus,
        Instant createdAt
) {
}
