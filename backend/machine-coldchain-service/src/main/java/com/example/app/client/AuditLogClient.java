package com.example.app.client;

import com.example.app.dto.event.AuditLogEvent;
import feign.RequestInterceptor;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@FeignClient(name = "identity-service", configuration = AuditLogClient.InternalAuthConfig.class)
public interface AuditLogClient {

    @PostMapping("/api/v1/audit-logs")
    void recordAuditLog(@RequestBody AuditLogEvent request);

    class InternalAuthConfig {
        @Bean
        RequestInterceptor gatewayHeaderInterceptor(
                @Value("${internal.gateway.secret:FV_INTERNAL_GATEWAY_SECRET_2026}") String secret) {
            return template -> {
                template.header("X-Gateway-Secret", secret);
                String userId = "0";
                String userRole = "MACHINE";
                String userName = null;
                if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
                    HttpServletRequest req = attrs.getRequest();
                    String reqUserId = req.getHeader("X-User-Id");
                    String reqUserRole = req.getHeader("X-User-Role");
                    String reqUserName = req.getHeader("X-User-Name");
                    if (reqUserId != null && !reqUserId.isBlank()) {
                        userId = reqUserId;
                    }
                    if (reqUserRole != null && !reqUserRole.isBlank()) {
                        userRole = reqUserRole;
                    }
                    if (reqUserName != null && !reqUserName.isBlank()) {
                        userName = reqUserName;
                    }
                }
                template.header("X-User-Id", userId);
                template.header("X-User-Role", userRole);
                if (userName != null) {
                    template.header("X-User-Name", userName);
                }
            };
        }
    }
}
