package com.example.app.dto.response;

import com.example.app.entity.Alert;

import java.time.LocalDateTime;

public record AlertResponse(
        Long id,
        Long machineId,
        String alertType,
        String severity,
        String message,
        String status,
        LocalDateTime createdAt,
        LocalDateTime resolvedAt,
        String resolvedBy,
        String resolutionNote,
        String type,
        LocalDateTime acknowledgedAt,
        String acknowledgedBy,
        String acknowledgeNote,
        Long simulatedAtEpochMs,
        Long publishedAtEpochMs
) {
    public AlertResponse(Long id, Long machineId, String alertType, String severity, String message,
                         String status, LocalDateTime createdAt, LocalDateTime resolvedAt,
                         String resolvedBy, String resolutionNote) {
        this(id, machineId, alertType, severity, message, status, createdAt, resolvedAt,
                resolvedBy, resolutionNote, alertType, null, null, null, null, null);
    }

    public static AlertResponse from(Alert alert) {
        return from(alert, null, null);
    }

    public static AlertResponse from(Alert alert, Long simulatedAtEpochMs, Long publishedAtEpochMs) {
        return new AlertResponse(
                alert.getId(),
                alert.getMachineId(),
                alert.getAlertType().name(),
                alert.getSeverity().name(),
                alert.getMessage(),
                alert.getStatus().name(),
                alert.getCreatedAt(),
                alert.getResolvedAt(),
                alert.getResolvedBy(),
                alert.getResolutionNote(),
                alert.getAlertType().name(),
                alert.getAcknowledgedAt(),
                alert.getAcknowledgedBy(),
                alert.getAcknowledgeNote(),
                simulatedAtEpochMs,
                publishedAtEpochMs
        );
    }

    public AlertResponse withTimestamps(Long simulatedAt, Long publishedAt) {
        return new AlertResponse(id, machineId, alertType, severity, message, status, createdAt, resolvedAt,
                resolvedBy, resolutionNote, type, acknowledgedAt, acknowledgedBy, acknowledgeNote,
                simulatedAt, publishedAt);
    }
}
