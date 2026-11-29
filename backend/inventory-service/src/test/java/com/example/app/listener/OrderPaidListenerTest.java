package com.example.app.listener;

import com.example.app.dto.OrderPaidEvent;
import com.example.app.entity.DispenseStatus;
import com.example.app.entity.Order;
import com.example.app.entity.OrderItem;
import com.example.app.entity.PaymentStatus;
import com.example.app.repository.OrderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.math.BigDecimal;
import java.util.Optional;

import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderPaidListenerTest {
    @Mock private OrderRepository orderRepository;
    @Mock private RabbitTemplate rabbitTemplate;
    @InjectMocks private OrderPaidListener listener;

    @Test
    void publishesOneDispenseCommandWithLineAndCorrelationData() {
        Order order = Order.builder()
                .orderCode("ORD-1").machineId(12L)
                .paymentStatus(PaymentStatus.SUCCESS).dispenseStatus(DispenseStatus.PENDING)
                .build();
        OrderItem item = OrderItem.builder()
                .id(44L).slotNumber(3).quantity(2)
                .unitPrice(BigDecimal.ONE).subtotal(BigDecimal.valueOf(2))
                .build();
        order.addItem(item);
        when(orderRepository.findByOrderCodeWithItems("ORD-1")).thenReturn(Optional.of(order));
        OrderPaidEvent event = OrderPaidEvent.builder()
                .orderCode("ORD-1").machineId(12L).correlationId("CORR-1").build();

        listener.onOrderPaid(event);

        verify(rabbitTemplate).convertAndSend(
                eq("freshvend.direct.exchange"), eq("order.dispense.key"),
                (Object) argThat(command -> {
                    com.example.app.dto.DispenseCommandMessage c =
                            (com.example.app.dto.DispenseCommandMessage) command;
                    return "ORD-1".equals(c.getOrderId())
                            && "3".equals(c.getSlotId())
                            && c.getQuantity() == 2
                            && c.getMachineId() == 12L
                            && c.getLineItemId() == 44L
                            && "CORR-1".equals(c.getCorrelationId());
                }));
    }

    @Test
    void duplicatePaidEventDoesNotPublish() {
        Order order = Order.builder()
                .orderCode("ORD-1").paymentStatus(PaymentStatus.SUCCESS)
                .dispenseStatus(DispenseStatus.DISPENSING).build();
        when(orderRepository.findByOrderCodeWithItems("ORD-1")).thenReturn(Optional.of(order));

        listener.onOrderPaid(OrderPaidEvent.builder().orderCode("ORD-1").correlationId("CORR-1").build());

        verifyNoInteractions(rabbitTemplate);
    }
}
