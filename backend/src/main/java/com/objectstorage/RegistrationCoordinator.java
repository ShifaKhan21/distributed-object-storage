package com.objectstorage;

import com.objectstorage.identity.AuthService;
import com.objectstorage.identity.RegisteredUser;
import com.objectstorage.quota.QuotaService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/**
 * Root application-layer orchestrator preserving the mandatory 1:1 invariant between
 * {@code users} and {@code storage_quotas} inside a single local PostgreSQL transaction.
 *
 * Sits in the root package ({@code com.objectstorage}) so {@code identity} and {@code quota}
 * remain decoupled with zero circular dependencies.
 */
@Service
public class RegistrationCoordinator {

    private final AuthService authService;
    private final QuotaService quotaService;

    public RegistrationCoordinator(AuthService authService, QuotaService quotaService) {
        this.authService = Objects.requireNonNull(authService, "authService must not be null");
        this.quotaService = Objects.requireNonNull(quotaService, "quotaService must not be null");
    }

    /**
     * Atomically creates an {@code ACTIVE} user and initializes their default 2 GiB quota.
     * Both writes participate in this single {@code REQUIRED} transaction; neither uses
     * {@code REQUIRES_NEW}. Any unchecked failure rolls back both database writes together.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public RegistrationResult register(RegistrationCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        RegisteredUser user = authService.createUser(command.email(), command.encodedPassword());
        long maxQuotaBytes = quotaService.initializeDefaultQuota(user.userId());
        return new RegistrationResult(
                user.userId(),
                user.email(),
                user.accountStatus(),
                maxQuotaBytes,
                user.createdAt()
        );
    }
}
