package com.example.app.service;

import com.example.app.dto.DispenseResultEvent;
import com.example.app.entity.DispenseStatus;
import com.example.app.entity.Order;
import com.example.app.entity.OrderItem;
import com.example.app.entity.PaymentStatus;
import com.example.app.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceDispenseResultTest {
    @Mock private OrderRepository orderRepository;
    @Mock private VietQRService vietQRService;
    private OrderService orderService;
    private Order order;

    @BeforeEach
    void setUp() {
        orderService = new OrderService(orderRepository, vietQRService);
        order = Order.builder().orderCode("ORD-1").machineId(1L)
                .paymentStatus(PaymentStatus.SUCCESS).dispenseStatus(DispenseStatus.DISPENSING).build();
        order.addItem(OrderItem.builder().id(21L).slotNumber(3).quantity(2).build());
        order.addItem(OrderItem.builder().id(22L).slotNumber(4).quantity(3).build());
        when(orderRepository.findByOrderCodeForUpdate("ORD-1")).thenReturn(Optional.of(order));
    }

    @Test
    void waitsForEveryLineAndDeductsEachOnlyOnce() {
        var first = event(3L, 21L, 2, "DISPENSED");
        assertEquals(2, orderService.applyDispenseResult(first));
        assertEquals(DispenseStatus.DISPENSING, order.getDispenseStatus());
        assertEquals(0, orderService.applyDispenseResult(first));
        assertEquals(3, orderService.applyDispenseResult(event(4L, 22L, 3, "DISPENSED")));
        assertEquals(DispenseStatus.DISPENSED, order.getDispenseStatus());
    }

    @Test
    void keepsJamAndVoucherWhenAnotherLineSucceedsLater() {
        assertEquals(0, orderService.applyDispenseResult(event(4L, 22L, 3, "JAMMED")));
        assertEquals("REFUND-1", order.getRefundVoucherCode());
        assertEquals(2, orderService.applyDispenseResult(event(3L, 21L, 2, "DISPENSED")));
        assertEquals(DispenseStatus.JAMMED, order.getDispenseStatus());
    }

    @Test
    void rejectsResultForDifferentLineOrQuantity() {
        assertThrows(IllegalArgumentException.class,
                () -> orderService.applyDispenseResult(event(3L, 22L, 2, "DISPENSED")));
        assertThrows(IllegalArgumentException.class,
                () -> orderService.applyDispenseResult(event(3L, 21L, 1, "DISPENSED")));
    }

    @Test
    void oldResultWithoutLineIdUsesQuantityFromSingleMatchingLine() {
        assertEquals(2, orderService.applyDispenseResult(
                new DispenseResultEvent("ORD-1", 1L, 3L, "DISPENSED", null, null)));
    }

    private DispenseResultEvent event(long slot, long line, int quantity, String status) {
        return new DispenseResultEvent("ORD-1", 1L, slot, status, "REFUND-1", null, null, line, quantity);
    }
}
