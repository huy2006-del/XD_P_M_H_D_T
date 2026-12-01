package com.example.app.controller;

import com.example.app.dto.LoginRequest;
import com.example.app.dto.LoginResponse;
import com.example.app.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "1. Authentication", description = "Đăng nhập & Cấp phát JWT Token | Gateway Route: /api/v1/auth/**")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    @Operation(
            summary = "Đăng nhập hệ thống lấy JWT Access Token",
            description = "**Role yêu cầu:** `PUBLIC` (Không cần token).\n\n" +
                    "**Gateway Route:** `POST http://localhost:8080/api/v1/auth/login`\n\n" +
                    "**Tài khoản mặc định:** `admin` / `admin123` (Role ADMIN) hoặc `operator` / `operator123` (Role OPERATOR)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Đăng nhập thành công, trả về token và thông tin user"),
            @ApiResponse(responseCode = "400", description = "Thiếu username hoặc password"),
            @ApiResponse(responseCode = "401", description = "Sai tên đăng nhập hoặc mật khẩu, hoặc tài khoản đã bị vô hiệu hóa")
    })
    public ResponseEntity<LoginResponse> login(@RequestBody @Valid LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @GetMapping("/me")
    @Operation(
            summary = "Lấy thông tin tài khoản đang đăng nhập từ JWT",
            description = "**Role yêu cầu:** Đã đăng nhập (`ADMIN` hoặc `OPERATOR`).\n\n" +
                    "**Gateway Route:** `GET http://localhost:8080/api/v1/auth/me`"
    )
    public ResponseEntity<LoginResponse.UserProfileDto> me(Authentication authentication) {
        return ResponseEntity.ok(authService.getCurrentUser(authentication.getName()));
    }

    @PostMapping("/refresh")
    @Operation(
            summary = "Làm mới JWT Access Token",
            description = "**Role yêu cầu:** `PUBLIC` (Truyền token qua Header `Authorization: Bearer <token>` hoặc body `{\"token\": \"...\"}`).\n\n" +
                    "**Gateway Route:** `POST http://localhost:8080/api/v1/auth/refresh`"
    )
    public ResponseEntity<LoginResponse> refresh(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader,
            @RequestBody(required = false) Map<String, String> body) {
        String token = (body != null && body.get("token") != null) ? body.get("token") : authHeader;
        return ResponseEntity.ok(authService.refreshToken(token));
    }

    @PostMapping("/logout")
    @Operation(
            summary = "Đăng xuất khỏi phiên làm việc",
            description = "**Role yêu cầu:** Đã đăng nhập (`ADMIN` hoặc `OPERATOR`).\n\n" +
                    "**Gateway Route:** `POST http://localhost:8080/api/v1/auth/logout`"
    )
    public ResponseEntity<Map<String, String>> logout(Authentication authentication) {
        return ResponseEntity.ok(authService.logout(authentication.getName()));
    }

    @PostMapping("/machine-token")
    @Operation(
            summary = "Cấp phát JWT Token dài hạn (30 ngày) cho thiết bị máy bán hàng",
            description = "**Role yêu cầu:** `PUBLIC`.\n\n" +
                    "**Gateway Route:** `POST http://localhost:8080/api/v1/auth/machine-token`\n\n" +
                    "**Body mẫu:** `{\"machineId\": \"1\", \"machineCode\": \"MC-LANDMARK-01\"}`"
    )
    public ResponseEntity<Map<String, String>> machineToken(@RequestBody Map<String, String> request) {
        return ResponseEntity.ok(authService.issueMachineToken(
                request.get("machineId"),
                request.get("machineCode")
        ));
    }
}