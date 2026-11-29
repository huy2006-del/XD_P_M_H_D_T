package com.example.app.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DispenseCommandMessage implements Serializable {

    private String orderId;
    private Integer slot;
    private Long machineId;
    private LocalDateTime timestamp;
    private Integer retryCount;
    private String eventId;
    private Long lineItemId;
    @Builder.Default
    private Integer quantity = 1;
    private String status;
    private String slotId;
    @Builder.Default
    private boolean simulateJam = false;
    private String correlationId;

    public DispenseCommandMessage(String orderId, Integer slot, Long machineId,
                                  LocalDateTime timestamp, Integer retryCount) {
        this(orderId, slot, machineId, timestamp, retryCount, null, null, 1, null,
                slot == null ? null : slot.toString(), false, null);
    }

    public void setQuantity(Integer quantity) {
        this.quantity = quantity == null ? 1 : quantity;
    }
}