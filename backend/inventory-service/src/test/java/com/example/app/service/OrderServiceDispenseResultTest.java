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

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceDispenseResultTest {

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private VietQRService vietQRService;

    private OrderService orderService;
    private Order order;

    @BeforeEach
    void setUp() {
        orderService = new OrderService(orderRepository, vietQRService);
        order = Order.builder()
                .orderCode("ORD-1")
                .machineId(1L)
                .paymentStatus(PaymentStatus.SUCCESS)
                .dispenseStatus(DispenseStatus.PENDING)
                .build();
        OrderItem item = OrderItem.builder()
                .id(10L)
                .slotNumber(3)
                .quantity(1)
                .unitPrice(BigDecimal.ONE)
                .subtotal(BigDecimal.ONE)
                .build();
        order.addItem(item);
        when(orderRepository.findByOrderCodeForUpdate("ORD-1")).thenReturn(Optional.of(order));
    }

    @Test
    void dispensedResultCompletesPendingOrderAndRequestsStockDeduction() {
        int quantityToDeduct = orderService.applyDispenseResult(
                new DispenseResultEvent("ORD-1", 1L, 3L, "DISPENSED", null, null));

        assertEquals(1, quantityToDeduct);
        assertEquals(DispenseStatus.DISPENSED, order.getDispenseStatus());
    }

    @Test
    void duplicateDispensedResultDoesNotRequestStockDeductionAgain() {
        order.setDispenseStatus(DispenseStatus.COMPLETED);

        int quantityToDeduct = orderService.applyDispenseResult(
                new DispenseResultEvent("ORD-1", 1L, 3L, "DISPENSED", null, null));

        assertEquals(0, quantityToDeduct);
    }

    @Test
    void jammedResultStoresRefundVoucherWithoutDeductingStock() {
        int quantityToDeduct = orderService.applyDispenseResult(
                new DispenseResultEvent("ORD-1", 1L, 3L, "JAMMED", "REFUND_VOUCHER_ORD-ABC", 100));

        assertEquals(0, quantityToDeduct);
        assertEquals(DispenseStatus.JAMMED, order.getDispenseStatus());
        assertEquals("REFUND_VOUCHER_ORD-ABC", order.getRefundVoucherCode());
    }
}
