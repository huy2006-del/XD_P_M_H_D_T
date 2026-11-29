package com.example.app.service;

import com.example.app.dto.OrderPaidEvent;
import com.example.app.dto.OrderResponse;
import com.example.app.dto.PaymentWebhookRequest;
import com.example.app.entity.Order;
import com.example.app.entity.PaymentStatus;
import com.example.app.exception.ResourceNotFoundException;
import com.example.app.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final OrderRepository orderRepository;
    private final RabbitTemplate rabbitTemplate;
    private final OrderService orderService;
    private final InventoryService inventoryService;

    @Value("${rabbitmq.exchange.order:freshvend.order.exchange}")
    private String exchange;

    @Value("${rabbitmq.routing.key.paid:order.paid}")
    private String routingKey;

    @Transactional
    public OrderResponse processWebhook(PaymentWebhookRequest request) {
        Order order = orderRepository.findByOrderCodeForUpdate(request.getOrderCode())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + request.getOrderCode()));

        // Tránh xử lý lại nếu đơn hàng đã được cập nhật thành công trước đó
        if (order.getPaymentStatus() == PaymentStatus.SUCCESS) {
            log.info("[DUPLICATE WEBHOOK IGNORED] correlationId={}, orderCode={}",
                    resolveCorrelationId(request, order), order.getOrderCode());
            return orderService.getOrderByCode(order.getOrderCode());
        }

        String responseCode = request.getResponseCode();
        if (responseCode == null || responseCode.isBlank()) {
            responseCode = "00";
        }
        String correlationId = resolveCorrelationId(request, order);
        if (!"00".equalsIgnoreCase(responseCode) && !"SUCCESS".equalsIgnoreCase(responseCode)) {
            order.setPaymentStatus(PaymentStatus.FAILED);
            orderRepository.save(order);
            log.warn("[PAYMENT FAILED] correlationId={}, orderCode={}, responseCode={}",
                    correlationId, order.getOrderCode(), responseCode);
            return orderService.getOrderByCode(order.getOrderCode());
        }

        if (request.getAmount().compareTo(order.getTotalAmount()) != 0) {
            throw new IllegalArgumentException("Payment amount must match the order total");
        }

        inventoryService.verifyStockBeforePayment(order);

        // 1. Cập nhật trạng thái thanh toán
        order.setPaymentStatus(PaymentStatus.SUCCESS);
        orderRepository.save(order);

        // 2. Bắn Event vào RabbitMQ
        String eventId = UUID.randomUUID().toString();
        OrderPaidEvent paidEvent = OrderPaidEvent.builder()
                .orderId(order.getId())
                .orderCode(order.getOrderCode())
                .machineId(order.getMachineId())
                .totalAmount(order.getTotalAmount())
                .paidAt(LocalDateTime.now())
                .eventId(eventId)
                .correlationId(correlationId)
                .simulateJam(request.isSimulateJam())
                .build();

        rabbitTemplate.convertAndSend(
                exchange == null ? "freshvend.order.exchange" : exchange,
                routingKey == null ? "order.paid" : routingKey,
                paidEvent);
        log.info("[ORDER_PAID PUBLISHED] correlationId={}, orderCode={}, orderId={}, machineId={}",
                correlationId, order.getOrderCode(), order.getId(), order.getMachineId());

        return orderService.getOrderByCode(order.getOrderCode());
    }

    private String resolveCorrelationId(PaymentWebhookRequest request, Order order) {
        if (request.getCorrelationId() != null && !request.getCorrelationId().isBlank()) {
            return request.getCorrelationId();
        }
        return "CORR-" + order.getOrderCode();
    }
}