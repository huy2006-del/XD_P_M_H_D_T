package com.example.app.dto;

/**
 * Kết quả nhả hàng do machine-coldchain-service gửi qua RabbitMQ.
 * status: DISPENSED | JAMMED; refundVoucherCode / refundPercent chỉ có khi JAMMED.
 */
public record DispenseResultEvent(
        String orderId,
        Long machineId,
        Long slotId,
        String status,
        String refundVoucherCode,
        Integer refundPercent,
        String eventId,
        Long lineItemId,
        Integer quantity
) {
    public DispenseResultEvent(String orderId, Long machineId, Long slotId, String status,
                               String refundVoucherCode, Integer refundPercent) {
        this(orderId, machineId, slotId, status, refundVoucherCode, refundPercent, null, null, 1);
    }

    public DispenseResultEvent {
        if (quantity == null) {
            quantity = 1;
        }
    }
}
