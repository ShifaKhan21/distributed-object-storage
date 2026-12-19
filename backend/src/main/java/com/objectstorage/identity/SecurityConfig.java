package com.objectstorage.identity;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

import java.util.Map;

/**
 * Initial Spring Security 7.2 foundation:
 * - Explicit OWASP Argon2id baseline (19 MiB, 2 iterations, 1 parallelism, 16B salt, 32B hash)
 *   wrapped in a single-algorithm DelegatingPasswordEncoder ({@code {argon2}}) for future migration.
 * - Fails closed on unknown/unprefixed stored hashes (no plaintext, NoOp, MD5, or SHA-256 fallback).
 * - Public GET /actuator/health only; all other routes require authentication.
 * - Disables browser form login, HTTP Basic, and default logout endpoint.
 * - Preserves CSRF protection, default security response headers, and Spring Session JDBC.
 * - Suppresses Spring Boot's auto-generated development user and password.
 */
@Configuration
@EnableWebSecurity
class SecurityConfig {

    static final String ARGON2_ENCODER_ID = "argon2";
    static final int ARGON2_SALT_LENGTH_BYTES = 16;
    static final int ARGON2_HASH_LENGTH_BYTES = 32;
    static final int ARGON2_PARALLELISM = 1;
    static final int ARGON2_MEMORY_KIB = 19_456; // 19 MiB (OWASP baseline)
    static final int ARGON2_ITERATIONS = 2;

    @Bean
    PasswordEncoder passwordEncoder() {
        // Constructor order verified via javap on spring-security-crypto-7.2.1.jar:
        // (saltLengthBytes, hashLengthBytes, parallelism, memoryKiB, iterations)
        Argon2PasswordEncoder argon2 = new Argon2PasswordEncoder(
                ARGON2_SALT_LENGTH_BYTES,
                ARGON2_HASH_LENGTH_BYTES,
                ARGON2_PARALLELISM,
                ARGON2_MEMORY_KIB,
                ARGON2_ITERATIONS
        );
        DelegatingPasswordEncoder delegating =
                new DelegatingPasswordEncoder(ARGON2_ENCODER_ID, Map.of(ARGON2_ENCODER_ID, argon2));
        // Reject unprefixed or unknown-prefix stored hashes cleanly without plaintext fallback.
        delegating.setDefaultPasswordEncoderForMatches(new PasswordEncoder() {
            @Override
            public String encode(CharSequence rawPassword) {
                throw new UnsupportedOperationException("Encoding without an explicit algorithm ID is forbidden");
            }

            @Override
            public boolean matches(CharSequence rawPassword, String encodedPassword) {
                return false;
            }
        });
        return delegating;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .anyRequest().authenticated()
                )
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                )
                .csrf(Customizer.withDefaults())
                .headers(Customizer.withDefaults())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
                        // Use setStatus (not sendError) so Servlet ERROR dispatch to /error is not
                        // intercepted by .anyRequest().authenticated() and masked as 401.
                        .accessDeniedHandler((request, response, accessDeniedException) ->
                                response.setStatus(HttpServletResponse.SC_FORBIDDEN))
                );
        return http.build();
    }

    @Bean
    UserDetailsService userDetailsService() {
        // Prevents Spring Boot from creating and logging a default in-memory development user.
        return username -> {
            throw new UsernameNotFoundException("User authentication endpoints are not yet enabled");
        };
    }
}
