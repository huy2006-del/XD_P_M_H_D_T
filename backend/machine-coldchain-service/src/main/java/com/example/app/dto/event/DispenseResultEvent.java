package com.example.app.dto.event;

/**
 * Sự kiện kết quả nhả hàng gửi sang inventory-service để cập nhật dispense_status của đơn.
 * status: DISPENSED | JAMMED. refundVoucherCode / refundPercent chỉ có khi JAMMED.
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
        Integer quantity,
        String correlationId
) {
    public DispenseResultEvent(String orderId, Long machineId, Long slotId, String status,
                               String refundVoucherCode, Integer refundPercent) {
        this(orderId, machineId, slotId, status, refundVoucherCode, refundPercent,
                null, null, 1, null);
    }
    public DispenseResultEvent(String orderId, Long machineId, Long slotId, String status,
                               String refundVoucherCode, Integer refundPercent, String eventId,
                               Long lineItemId, Integer quantity) {
        this(orderId, machineId, slotId, status, refundVoucherCode, refundPercent,
                eventId, lineItemId, quantity, null);
    }

    public DispenseResultEvent {
        if (quantity == null) {
            quantity = 1;
        }
    }
}
