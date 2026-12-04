package com.example.app.config;

import com.example.app.entity.User;
import com.example.app.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "freshvend.seed-data", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class DataSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${FRESHVEND_ADMIN_USERNAME:admin}")
    private String adminUsername;

    @Value("${FRESHVEND_OPERATOR_USERNAME:operator}")
    private String operatorUsername;

    @Value("${FRESHVEND_ADMIN_PASSWORD:}")
    private String adminPassword;

    @Value("${FRESHVEND_OPERATOR_PASSWORD:}")
    private String operatorPassword;

    @Override
    public void run(String... args) {
        if (!adminPassword.isBlank() && !userRepository.existsByUsername(adminUsername)) {
            User admin = User.builder()
                    .username(adminUsername)
                    .password(passwordEncoder.encode(adminPassword))
                    .firstName("System")
                    .lastName("Admin")
                    .email(adminUsername + "@freshvend.com")
                    .role("ADMIN")
                    .build();
            userRepository.save(admin);
            log.info("Initialized ADMIN user");
        }

        if (!operatorPassword.isBlank() && !userRepository.existsByUsername(operatorUsername)) {
            User operator = User.builder()
                    .username(operatorUsername)
                    .password(passwordEncoder.encode(operatorPassword))
                    .firstName("Field")
                    .lastName("Operator")
                    .email(operatorUsername + "@freshvend.com")
                    .role("OPERATOR")
                    .build();
            userRepository.save(operator);
            log.info("Initialized OPERATOR user");
        }
    }
}
