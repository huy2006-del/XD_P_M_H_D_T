package com.example.app.dto.response;

public record DispenseNotification(
        String orderId,
        Long machineId,
        Long slotId,
        String status,
        String message,
        String refundVoucherCode,
        Integer refundPercent,
        String eventId,
        Long lineItemId,
        Integer quantity,
        String correlationId
) {
    public DispenseNotification(String orderId, Long machineId, Long slotId, String status,
                                String message, String refundVoucherCode, Integer refundPercent) {
        this(orderId, machineId, slotId, status, message, refundVoucherCode, refundPercent,
                null, null, 1, null);
    }
    public DispenseNotification(String orderId, Long machineId, Long slotId, String status,
                                String message, String refundVoucherCode, Integer refundPercent,
                                String eventId, Long lineItemId, Integer quantity) {
        this(orderId, machineId, slotId, status, message, refundVoucherCode, refundPercent,
                eventId, lineItemId, quantity, null);
    }

    public DispenseNotification {
        if (quantity == null) {
            quantity = 1;
        }
    }
}
