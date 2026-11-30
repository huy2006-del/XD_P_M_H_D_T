package com.example.app.service;

import com.example.app.dto.OrderResponse;
import com.example.app.dto.PaymentWebhookRequest;
import com.example.app.entity.Order;
import com.example.app.entity.PaymentStatus;
import com.example.app.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {
    @Mock private OrderRepository orderRepository;
    @Mock private RabbitTemplate rabbitTemplate;
    @Mock private OrderService orderService;
    @Mock private InventoryService inventoryService;
    private PaymentService service;
    private Order order;

    @BeforeEach
    void setUp() {
        service = new PaymentService(orderRepository, rabbitTemplate, orderService, inventoryService);
        order = Order.builder()
                .id(10L).orderCode("ORD-1").machineId(12L)
                .totalAmount(new BigDecimal("50000"))
                .paymentStatus(PaymentStatus.PENDING)
                .build();
        when(orderRepository.findByOrderCodeForUpdate("ORD-1")).thenReturn(Optional.of(order));
        when(orderService.getOrderByCode("ORD-1")).thenReturn(mock(OrderResponse.class));
    }

    @Test
    void failedResponseDoesNotPublishPaidEvent() {
        PaymentWebhookRequest request = new PaymentWebhookRequest();
        request.setOrderCode("ORD-1");
        request.setAmount(new BigDecimal("50000"));
        request.setResponseCode("FAILED");
        request.setCorrelationId("CORR-1");

        service.processWebhook(request);

        assertEquals(PaymentStatus.FAILED, order.getPaymentStatus());
        verify(orderRepository).save(order);
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void successfulResponsePublishesPaidEventOnce() {
        PaymentWebhookRequest request = new PaymentWebhookRequest();
        request.setOrderCode("ORD-1");
        request.setAmount(new BigDecimal("50000"));
        request.setResponseCode("SUCCESS");
        request.setCorrelationId("CORR-1");

        service.processWebhook(request);

        assertEquals(PaymentStatus.SUCCESS, order.getPaymentStatus());
        verify(rabbitTemplate).convertAndSend(
                eq("freshvend.order.exchange"), eq("order.paid"), (Object) any());
    }

    @Test
    void duplicateSuccessfulWebhookIsIgnored() {
        order.setPaymentStatus(PaymentStatus.SUCCESS);
        PaymentWebhookRequest request = new PaymentWebhookRequest();
        request.setOrderCode("ORD-1");
        request.setAmount(new BigDecimal("50000"));

        service.processWebhook(request);

        verify(orderRepository, never()).save(order);
        verifyNoInteractions(rabbitTemplate);
    }
}
