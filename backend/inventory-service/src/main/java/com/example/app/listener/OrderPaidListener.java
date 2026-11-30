package com.example.app.listener;

import com.example.app.config.RabbitConfig;
import com.example.app.dto.DispenseCommandMessage;
import com.example.app.dto.OrderPaidEvent;
import com.example.app.entity.DispenseStatus;
import com.example.app.entity.Order;
import com.example.app.entity.OrderItem;
import com.example.app.entity.PaymentStatus;
import com.example.app.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderPaidListener {
    private final OrderRepository orderRepository;
    private final RabbitTemplate rabbitTemplate;

    @Transactional
    @RabbitListener(queues = RabbitConfig.QUEUE_NAME)
    public void onOrderPaid(OrderPaidEvent event) {
        String correlationId = event.getCorrelationId() != null && !event.getCorrelationId().isBlank()
                ? event.getCorrelationId()
                : "CORR-" + event.getOrderCode();
        Order order = orderRepository.findByOrderCodeForUpdate(event.getOrderCode()).orElse(null);
        if (order == null) {
            log.warn("[ORDER_PAID IGNORED] correlationId={}, orderCode={}, reason=order-not-found",
                    correlationId, event.getOrderCode());
            return;
        }
        if (order.getPaymentStatus() != PaymentStatus.SUCCESS) {
            log.warn("[ORDER_PAID IGNORED] correlationId={}, orderCode={}, reason=payment-not-success",
                    correlationId, order.getOrderCode());
            return;
        }
        if (order.getDispenseStatus() != DispenseStatus.PENDING) {
            log.info("[DUPLICATE ORDER_PAID IGNORED] correlationId={}, orderCode={}, currentDispenseStatus={}",
                    correlationId, order.getOrderCode(), order.getDispenseStatus());
            return;
        }

        order.setDispenseStatus(DispenseStatus.DISPENSING);
        orderRepository.save(order);

        for (OrderItem item : order.getItems()) {
            String lineEventId = order.getOrderCode() + "#" + item.getId();
            Integer quantity = item.getQuantity() == null ? 1 : item.getQuantity();
            String slotId = String.valueOf(item.getSlotNumber());
            DispenseCommandMessage command = DispenseCommandMessage.builder()
                    .orderId(order.getOrderCode())
                    .slot(item.getSlotNumber())
                    .slotId(slotId)
                    .machineId(order.getMachineId())
                    .timestamp(LocalDateTime.now())
                    .retryCount(0)
                    .eventId(lineEventId)
                    .lineItemId(item.getId())
                    .quantity(quantity)
                    .status("DISPENSING")
                    .simulateJam(event.isSimulateJam())
                    .correlationId(correlationId)
                    .build();
            rabbitTemplate.convertAndSend(RabbitConfig.DIRECT_EXCHANGE_NAME,
                    RabbitConfig.DISPENSE_ROUTING_KEY, command);
            log.info("[DISPENSE COMMAND PUBLISHED] correlationId={}, orderCode={}, lineItemId={}, machineId={}, slotId={}, quantity={}",
                    correlationId, order.getOrderCode(), item.getId(), order.getMachineId(), slotId, quantity);
        }
    }
}
