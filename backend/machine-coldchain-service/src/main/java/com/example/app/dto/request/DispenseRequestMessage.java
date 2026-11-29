package com.example.app.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import com.fasterxml.jackson.annotation.JsonAlias;

public record DispenseRequestMessage(
        @NotBlank String orderId,
        @NotBlank String machineId,
        @NotBlank @JsonAlias({"slot", "slotNumber"}) String slotId,
        boolean simulateJam,
        @Min(0) int retryCount,
        String eventId,
        Long lineItemId,
        @Min(1) Integer quantity,
        String status,
        String correlationId
) {
    public DispenseRequestMessage {
        if (quantity == null) {
            quantity = 1;
        }
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = eventId != null && !eventId.isBlank() ? eventId : orderId;
        }
    }

    public DispenseRequestMessage(String orderId, String machineId, String slotId, boolean simulateJam) {
        this(orderId, machineId, slotId, simulateJam, 0, null, null, 1, null, null);
    }

    public DispenseRequestMessage(String orderId, String machineId, String slotId,
                                  boolean simulateJam, int retryCount) {
        this(orderId, machineId, slotId, simulateJam, retryCount, null, null, 1, null, null);
    }
    public DispenseRequestMessage(String orderId, String machineId, String slotId, boolean simulateJam,
                                  int retryCount, String eventId, Long lineItemId,
                                  Integer quantity, String status) {
        this(orderId, machineId, slotId, simulateJam, retryCount, eventId, lineItemId, quantity, status, null);
    }

    public DispenseRequestMessage withRetryCount(int updatedRetryCount) {
        return new DispenseRequestMessage(orderId, machineId, slotId, simulateJam, updatedRetryCount,
                eventId, lineItemId, quantity, status, correlationId);
    }
}
