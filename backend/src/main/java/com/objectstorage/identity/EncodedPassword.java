package com.objectstorage.identity;

import java.util.Objects;

/**
 * Explicit value wrapper for an already-encoded password hash.
 *
 * Internal persistence boundary only — does NOT perform password hashing.
 * Argon2id encoding and authentication will be added in a subsequent stage.
 * {@link #toString()} is redacted so logs and diagnostics never expose hash material.
 */
public record EncodedPassword(String value) {

    public EncodedPassword {
        Objects.requireNonNull(value, "encodedPassword must not be null");
        if (value.trim().isEmpty()) {
            throw new IllegalArgumentException("encodedPassword must not be blank");
        }
        if (value.length() > UserEntity.MAX_PASSWORD_HASH_LENGTH) {
            throw new IllegalArgumentException(
                    "encodedPassword length must not exceed " + UserEntity.MAX_PASSWORD_HASH_LENGTH);
        }
    }

    @Override
    public String toString() {
        return "EncodedPassword[REDACTED]";
    }
}
