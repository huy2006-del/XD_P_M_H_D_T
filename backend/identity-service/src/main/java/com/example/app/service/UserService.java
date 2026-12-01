package com.example.app.service;

import com.example.app.dto.AuditLogRequest;
import com.example.app.dto.UserCreationRequest;
import com.example.app.dto.UserResponse;
import com.example.app.entity.AuditAction;
import com.example.app.entity.User;
import com.example.app.repository.UserRepository;
import lombok.AccessLevel;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Locale;

@Slf4j
@Service
@FieldDefaults(level = AccessLevel.PRIVATE)
public class UserService {
    final UserRepository userRepository;
    final PasswordEncoder passwordEncoder;
    final AuditLogService auditLogService;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder, AuditLogService auditLogService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditLogService = auditLogService;
    }

    public UserResponse createUser(UserCreationRequest request) {
        if (userRepository.existsByUsername(request.getUsername())) {
            throw new RuntimeException("User already exists");
        }

        String requestedRole = request.getRole() != null && !request.getRole().isBlank()
                ? request.getRole().trim().toUpperCase(Locale.ROOT)
                : "OPERATOR";
        if (!"ADMIN".equals(requestedRole) && !"OPERATOR".equals(requestedRole)) {
            throw new RuntimeException("Invalid role: must be ADMIN or OPERATOR");
        }

        User user = new User();
        user.setUsername(request.getUsername());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setFirstName(request.getFirstName());
        user.setLastName(request.getLastName());
        user.setEmail(request.getEmail());
        user.setRole(requestedRole);

        User savedUser = userRepository.save(user);

        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            String actor = auth != null && auth.getName() != null ? auth.getName() : "admin";
            auditLogService.createAuditLog(AuditLogRequest.builder()
                    .action(AuditAction.USER_CREATED)
                    .username(actor)
                    .details("Tạo tài khoản " + savedUser.getUsername() + " với vai trò " + requestedRole)
                    .build());
        } catch (Exception ex) {
            log.warn("Failed to record USER_CREATED audit log: {}", ex.getMessage());
        }

        return UserResponse.builder()
                .id(savedUser.getId())
                .username(savedUser.getUsername())
                .firstName(savedUser.getFirstName())
                .lastName(savedUser.getLastName())
                .email(savedUser.getEmail())
                .role(savedUser.getRole())
                .build();
    }

    public List<UserResponse> getUsers() {
        return userRepository.findAll().stream()
                .map(user -> UserResponse.builder()
                        .id(user.getId())
                        .username(user.getUsername())
                        .firstName(user.getFirstName())
                        .lastName(user.getLastName())
                        .email(user.getEmail())
                        .role(user.getRole())
                        .build())
                .toList();
    }
}
