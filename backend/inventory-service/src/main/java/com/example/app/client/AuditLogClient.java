package com.example.app.client;

import com.example.app.dto.AuditLogEvent;
import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "identity-service", configuration = AuditLogClient.AuthenticationConfig.class)
public interface AuditLogClient {

    @PostMapping("/api/v1/audit-logs")
    void recordAuditLog(@RequestBody AuditLogEvent request);

    class AuthenticationConfig {
        @Bean
        RequestInterceptor auditIdentity(@Value("${internal.gateway.secret}") String secret) {
            return request -> {
                if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken auth) {
                    request.header("X-Gateway-Secret", secret);
                    request.header("X-User-Id", auth.getToken().getClaimAsString("userId"));
                    request.header("X-User-Role", auth.getToken().getClaimAsString("role"));
                }
            };
        }
    }
}
