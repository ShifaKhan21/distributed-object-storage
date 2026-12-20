package com.objectstorage.identity;

import com.objectstorage.common.exception.ProblemDetailFactory;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Enforces two server-side session invariants on every authenticated request:
 * 1. Independent 7-day absolute session lifetime (anchored to login, never extended by activity).
 * 2. Live account status check so disabling/purging a user immediately invalidates existing sessions.
 */
class SessionValidationFilter extends OncePerRequestFilter {

    static final String ABSOLUTE_EXPIRES_AT_ATTR = "objectstorage.session.absoluteExpiresAt";

    private final AuthService authService;
    private final Clock clock;
    private final ProblemDetailFactory problemDetailFactory;

    SessionValidationFilter(AuthService authService,
                            Clock clock,
                            ProblemDetailFactory problemDetailFactory) {
        this.authService = Objects.requireNonNull(authService, "authService must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.problemDetailFactory = Objects.requireNonNull(
                problemDetailFactory, "problemDetailFactory must not be null");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof AuthenticatedUser user) {
            HttpSession session = request.getSession(false);
            if (isAbsoluteExpired(session)) {
                invalidateAndClear(session);
                if (!isPublicAuthEntry(request)) {
                    problemDetailFactory.writeResponse(
                            request,
                            response,
                            HttpStatus.UNAUTHORIZED,
                            "session-expired",
                            "Session Expired",
                            "Your session has expired. Please sign in again.",
                            "SESSION_EXPIRED");
                    return;
                }
            } else {
                var activeRole = authService.findActiveRole(user.userId());
                if (activeRole.isEmpty() || activeRole.get() != user.role()) {
                    invalidateAndClear(session);
                    if (!isPublicAuthEntry(request)) {
                        problemDetailFactory.writeResponse(
                                request,
                                response,
                                HttpStatus.UNAUTHORIZED,
                                "unauthorized",
                                "Unauthorized",
                                "Your session is no longer valid. Please sign in again.",
                                "UNAUTHORIZED");
                        return;
                    }
                }
            }
        }
        filterChain.doFilter(request, response);
    }

    private static boolean isPublicAuthEntry(HttpServletRequest request) {
        String path = request.getRequestURI();
        return "/api/v1/auth/csrf".equals(path)
                || "/api/v1/auth/login".equals(path)
                || "/api/v1/auth/register".equals(path)
                || "/actuator/health".equals(path);
    }

    private boolean isAbsoluteExpired(HttpSession session) {
        if (session == null) {
            return true;
        }
        Object attr = session.getAttribute(ABSOLUTE_EXPIRES_AT_ATTR);
        if (!(attr instanceof Instant absoluteExpiresAt)) {
            return true;
        }
        return !clock.instant().isBefore(absoluteExpiresAt);
    }

    private static void invalidateAndClear(HttpSession session) {
        SecurityContextHolder.clearContext();
        if (session != null) {
            try {
                session.invalidate();
            } catch (IllegalStateException ignored) {
                // Session was already invalidated concurrently.
            }
        }
    }
}
