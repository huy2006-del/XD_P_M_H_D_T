package com.example.app.dto.response;

public record DispenseNotification(
        String orderId,
        Long machineId,
        Long slotId,
        String slotCode,
        String status,
        String message,
        String refundVoucherCode,
        Integer refundPercent,
        String eventId,
        Long lineItemId,
        Integer quantity,
        String correlationId,
        Long simulatedAtEpochMs,
        Long publishedAtEpochMs
) {
    public DispenseNotification(String orderId, Long machineId, Long slotId, String status,
                                String message, String refundVoucherCode, Integer refundPercent) {
        this(orderId, machineId, slotId, null, status, message, refundVoucherCode, refundPercent,
                null, null, 1, null, null, null);
    }
    public DispenseNotification(String orderId, Long machineId, Long slotId, String status,
                                String message, String refundVoucherCode, Integer refundPercent,
                                String eventId, Long lineItemId, Integer quantity) {
        this(orderId, machineId, slotId, null, status, message, refundVoucherCode, refundPercent,
                eventId, lineItemId, quantity, null, null, null);
    }

    public DispenseNotification(String orderId, Long machineId, Long slotId, String status,
                                String message, String refundVoucherCode, Integer refundPercent,
                                String eventId, Long lineItemId, Integer quantity, String correlationId) {
        this(orderId, machineId, slotId, null, status, message, refundVoucherCode, refundPercent,
                eventId, lineItemId, quantity, correlationId, null, null);
    }

    public DispenseNotification {
        if (quantity == null) {
            quantity = 1;
        }
    }

    public DispenseNotification withSlotCode(String slotCode) {
        return new DispenseNotification(orderId, machineId, slotId, slotCode, status, message, refundVoucherCode,
                refundPercent, eventId, lineItemId, quantity, correlationId, simulatedAtEpochMs, publishedAtEpochMs);
    }

    public DispenseNotification withTimestamps(Long simulatedAt, Long publishedAt) {
        return new DispenseNotification(orderId, machineId, slotId, slotCode, status, message, refundVoucherCode,
                refundPercent, eventId, lineItemId, quantity, correlationId, simulatedAt, publishedAt);
    }
}
