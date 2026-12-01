package com.example.app.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Blocks direct requests to machine-coldchain-service (port 8083) that bypass API Gateway.
 * WebSocket handshake (/ws-freshvend) and OpenAPI docs remain accessible.
 */
@Component
public class GatewayInternalAuthFilter extends OncePerRequestFilter {

    @Value("${internal.gateway.secret:FV_INTERNAL_GATEWAY_SECRET_2026}")
    private String internalGatewaySecret;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String uri = request.getRequestURI();
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())
                || uri.startsWith("/ws-freshvend")
                || uri.startsWith("/swagger-ui")
                || uri.startsWith("/v3/api-docs")) {
            filterChain.doFilter(request, response);
            return;
        }

        String gatewaySecret = request.getHeader("X-Gateway-Secret");
        if (gatewaySecret == null || !gatewaySecret.equals(internalGatewaySecret)) {
            response.setStatus(HttpStatus.FORBIDDEN.value());
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(
                    "{\"status\":403,\"error\":\"Forbidden\",\"message\":\"Direct access to machine-coldchain-service is blocked\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }
}
