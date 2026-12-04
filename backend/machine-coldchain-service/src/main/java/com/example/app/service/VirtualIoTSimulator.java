package com.example.app.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Generates simulated machine telemetry inside the Spring Boot application.
 */
@Component
@ConditionalOnProperty(name = "freshvend.auto-simulate-telemetry", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class VirtualIoTSimulator {

    private final TelemetryService telemetryService;

    @Scheduled(fixedRate = 10_000)
    public void generateTelemetry() {
        telemetryService.captureOnlineMachines();
        log.info("[VirtualIoTSimulator] Phần mềm mô phỏng đang sinh telemetry định kỳ (10s) cho máy ONLINE...");
    }
}
