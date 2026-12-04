package com.example.app.service;

import com.example.app.dto.AuditLogRequest;
import com.example.app.dto.LoginRequest;
import com.example.app.dto.LoginResponse;
import com.example.app.entity.AuditAction;
import com.example.app.entity.User;
import com.example.app.repository.UserRepository;
import io.jsonwebtoken.Claims;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.experimental.NonFinal;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class AuthService {

    UserRepository userRepository;
    PasswordEncoder passwordEncoder;
    JwtTokenProvider jwtTokenProvider;
    AuditLogService auditLogService;

    @NonFinal
    @Value("${FRESHVEND_ALLOWED_LOGIN_USERS:}")
    List<String> allowedLoginUsers = List.of();

    public LoginResponse login(LoginRequest request) {
        if (!allowedLoginUsers.isEmpty() && !allowedLoginUsers.contains(request.getUsername())) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Tên đăng nhập hoặc mật khẩu không chính xác");
        }

        User user = userRepository.findByUsername(request.getUsername())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Tên đăng nhập hoặc mật khẩu không chính xác"));

        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Tên đăng nhập hoặc mật khẩu không chính xác");
        }

        String role = user.getRole() != null ? user.getRole() : "OPERATOR";
        String token = jwtTokenProvider.generateToken(user.getId(), user.getUsername(), role);

        try {
            auditLogService.createAuditLog(AuditLogRequest.builder()
                    .action(AuditAction.USER_LOGIN)
                    .username(user.getUsername())
                    .details("Đăng nhập thành công với vai trò " + role)
                    .build());
        } catch (Exception ex) {
            log.warn("Failed to record USER_LOGIN audit log: {}", ex.getMessage());
        }

        return LoginResponse.builder()
                .token(token)
                .user(LoginResponse.UserProfileDto.builder()
                        .id(user.getId())
                        .username(user.getUsername())
                        .role(role)
                        .build())
                .build();
    }

    public LoginResponse.UserProfileDto getCurrentUser(String userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy người dùng"));
        String role = user.getRole() != null ? user.getRole() : "OPERATOR";
        return LoginResponse.UserProfileDto.builder()
                .id(user.getId())
                .username(user.getUsername())
                .role(role)
                .build();
    }

    public LoginResponse refreshToken(String authHeaderOrToken) {
        if (authHeaderOrToken == null || authHeaderOrToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu token để làm mới");
        }
        String rawToken = authHeaderOrToken.startsWith("Bearer ")
                ? authHeaderOrToken.substring(7).trim()
                : authHeaderOrToken.trim();

        if (!jwtTokenProvider.validateToken(rawToken)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token không hợp lệ hoặc đã hết hạn");
        }

        Claims claims = jwtTokenProvider.getClaimsFromToken(rawToken);
        String userId = claims.get("userId") != null ? String.valueOf(claims.get("userId")) : claims.getSubject();

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Tài khoản không tồn tại"));
        if (!allowedLoginUsers.isEmpty() && !allowedLoginUsers.contains(user.getUsername())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Tài khoản không được phép đăng nhập");
        }

        String role = user.getRole() != null ? user.getRole() : "OPERATOR";
        String newToken = jwtTokenProvider.generateToken(user.getId(), user.getUsername(), role);

        return LoginResponse.builder()
                .token(newToken)
                .user(LoginResponse.UserProfileDto.builder()
                        .id(user.getId())
                        .username(user.getUsername())
                        .role(role)
                        .build())
                .build();
    }

    public Map<String, String> logout(String userId) {
        String username = userRepository.findById(userId)
                .map(User::getUsername)
                .orElse(userId);
        try {
            auditLogService.createAuditLog(AuditLogRequest.builder()
                    .action(AuditAction.USER_LOGOUT)
                    .username(username)
                    .details("Đăng xuất khỏi hệ thống")
                    .build());
        } catch (Exception ex) {
            log.warn("Failed to record logout audit log: {}", ex.getMessage());
        }
        return Map.of("message", "Đăng xuất thành công");
    }

    public Map<String, String> issueMachineToken(String machineId, String machineCode) {
        if (machineId == null || machineId.isBlank() || machineCode == null || machineCode.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu machineId hoặc machineCode");
        }
        String machineToken = jwtTokenProvider.generateMachineToken(machineId, machineCode);
        return Map.of(
                "token", machineToken,
                "machineId", machineId,
                "machineCode", machineCode,
                "role", "MACHINE"
        );
    }
}
