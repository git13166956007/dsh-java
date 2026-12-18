package io.github.git13166956007.aster.security;

import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import tools.jackson.databind.ObjectMapper;
import java.util.Arrays;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import io.github.git13166956007.aster.observability.TraceFilter;


@Configuration
@DependsOnDatabaseInitialization
public class SecurityConfiguration {
    @Bean
    public ApiKeyStore apiKeyStore(
            @Value("${aster.security.admin-api-key:}") String adminApiKey,
            Environment environment,
            ObjectMapper objectMapper) {
        boolean persistent = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        ApiKeyStore store;
        if (persistent) {
            store = new MariaDbApiKeyStore(
                    environment.getProperty("aster.persistence.jdbc-url"),
                    environment.getProperty("aster.persistence.username"),
                    environment.getProperty("aster.persistence.password"),
                    objectMapper);
        } else {
            store = new InMemoryApiKeyStore();
        }
        if (adminApiKey != null && !adminApiKey.isBlank()) {
            try {
                store.register(adminApiKey, new Principal("admin", "default", Set.of("admin")));
            } catch (Exception exception) {
                System.err.println("[aster] failed to register admin API key: " + exception.getMessage());
            }
        }
        return store;
    }

    @Bean
    public AuditLogger auditLogger(Environment environment) {
        boolean persistent = Boolean.parseBoolean(environment.getProperty("aster.persistence.enabled", "false"));
        if (persistent) {
            return new MariaDbAuditLogger(
                    environment.getProperty("aster.persistence.jdbc-url"),
                    environment.getProperty("aster.persistence.username"),
                    environment.getProperty("aster.persistence.password"),
                    500);
        }
        return new InMemoryAuditLogger(10000);
    }

    @Bean
    public FilterRegistrationBean<TraceFilter> traceFilter() {
        FilterRegistrationBean<TraceFilter> registration =
                new FilterRegistrationBean<>(new TraceFilter());
        registration.addUrlPatterns("/api/v1/*");
        registration.setOrder(-1);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<HostHeaderFilter> hostHeaderFilter(
            @Value("${aster.security.allowed-hosts:localhost,127.0.0.1,[::1]}") String[] allowedHosts) {
        FilterRegistrationBean<HostHeaderFilter> registration =
                new FilterRegistrationBean<HostHeaderFilter>(new HostHeaderFilter(Arrays.asList(allowedHosts)));
        registration.addUrlPatterns("/api/v1/*");
        registration.setOrder(0);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<AuthenticationFilter> authenticationFilter(
            ApiKeyStore apiKeyStore,
            @Value("${aster.security.enforce-authentication:false}") boolean enforce,
            AuditLogger auditLogger,
            Environment environment,
            @Value("${aster.security.auth-rate-limit.max-failures:10}") int maxFailures,
            @Value("${aster.security.auth-rate-limit.failure-window-seconds:300}") int failureWindowSeconds,
            @Value("${aster.security.auth-rate-limit.block-seconds:300}") int blockSeconds) {
        boolean oidcEnabled = Boolean.parseBoolean(environment.getProperty("aster.security.oidc.enabled", "false"));
        OidcJwtAuthenticator oidcAuthenticator = null;
        if (oidcEnabled) {
            oidcAuthenticator = new OidcJwtAuthenticator(
                    environment.getProperty("aster.security.oidc.discovery-url"),
                    environment.getProperty("aster.security.oidc.issuer"),
                    environment.getProperty("aster.security.oidc.audience"),
                    environment.getProperty("aster.security.oidc.tenant-claim", "tid"),
                    environment.getProperty("aster.security.oidc.default-tenant", "default"),
                    java.util.Arrays.asList(environment.getProperty(
                            "aster.security.oidc.roles-claims", "roles").split(",")),
                    parseGroupRoles(environment.getProperty("aster.security.oidc.group-roles", "")),
                    Long.parseLong(environment.getProperty("aster.security.oidc.key-cache-seconds", "3600")),
                    java.time.Clock.systemUTC());
        }
        FilterRegistrationBean<AuthenticationFilter> registration =
                new FilterRegistrationBean<AuthenticationFilter>(new AuthenticationFilter(
                        apiKeyStore,
                        enforce,
                        new LoginRateLimiter(
                                maxFailures,
                                java.time.Duration.ofSeconds(failureWindowSeconds),
                                java.time.Duration.ofSeconds(blockSeconds)),
                        auditLogger,
                        oidcAuthenticator));
        registration.addUrlPatterns("/api/v1/*");
        registration.setOrder(1);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<AdminAuthorizationFilter> adminAuthorizationFilter() {
        FilterRegistrationBean<AdminAuthorizationFilter> registration =
                new FilterRegistrationBean<>(new AdminAuthorizationFilter());
        registration.addUrlPatterns("/api/v1/*");
        registration.setOrder(2);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<SecurityContextFilter> securityContextFilter() {
        FilterRegistrationBean<SecurityContextFilter> registration =
                new FilterRegistrationBean<>(new SecurityContextFilter());
        registration.addUrlPatterns("/api/v1/*");
        registration.setOrder(3);
        return registration;
    }

    private static java.util.Map<String, java.util.Set<String>> parseGroupRoles(String configured) {
        java.util.Map<String, java.util.Set<String>> result = new java.util.LinkedHashMap<String,
                java.util.Set<String>>();
        for (String entry : configured.split(";")) {
            if (entry.isBlank()) continue;
            String[] parts = entry.split("=", 2);
            if (parts.length != 2) {
                throw new IllegalArgumentException("OIDC group-roles must use group=role1,role2; invalid: " + entry);
            }
            String group = parts[0].trim();
            java.util.Set<String> roles = new java.util.LinkedHashSet<String>();
            for (String role : parts[1].split(",")) {
                if (!role.isBlank()) roles.add(role.trim());
            }
            result.put(group, java.util.Set.copyOf(roles));
        }
        return java.util.Map.copyOf(result);
    }
}
