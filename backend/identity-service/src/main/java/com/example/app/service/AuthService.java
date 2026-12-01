package com.example.app.service;

import com.example.app.dto.AuditLogRequest;
import com.example.app.dto.LoginRequest;
import com.example.app.dto.LoginResponse;
import com.example.app.entity.AuditAction;
import com.example.app.entity.User;
import com.example.app.repository.UserRepository;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class AuthService {

    UserRepository userRepository;
    PasswordEncoder passwordEncoder;
    JwtTokenProvider jwtTokenProvider;
    AuditLogService auditLogService;

    public LoginResponse login(LoginRequest request) {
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
}
