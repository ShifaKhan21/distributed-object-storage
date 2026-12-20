package com.objectstorage.upload;

public enum UploadSessionState {
    INITIATING,
    UPLOADING,
    COMPLETING,
    PENDING_VERIFICATION,
    COMPLETED,
    CANCELLED,
    EXPIRED,
    FAILED;

    boolean isActive() {
        return this == INITIATING || this == UPLOADING || this == COMPLETING || this == PENDING_VERIFICATION;
    }
}
