package com.example.app.service;

import com.example.app.dto.CreateOrderRequest;
import com.example.app.dto.DispenseResultEvent;
import com.example.app.dto.OrderItemResponse;
import com.example.app.dto.OrderItemRequest;
import com.example.app.dto.OrderResponse;
import com.example.app.entity.*;
import com.example.app.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final VietQRService vietQRService; // <-- 1. Inject VietQRService vào đây

    @Transactional
    public OrderResponse createOrder(CreateOrderRequest request) {
        orderRepository.lockOrderCodeSequence();
        String orderCode = generateOrderCode();

        BigDecimal totalAmount = BigDecimal.ZERO;

        Order order = Order.builder()
                .orderCode(orderCode)
                .machineId(request.getMachineId())
                .paymentMethod(request.getPaymentMethod())
                .paymentStatus(PaymentStatus.PENDING)
                .dispenseStatus(DispenseStatus.PENDING)
                .build();

        for (OrderItemRequest itemReq : request.getItems()) {
            BigDecimal subtotal = itemReq.getUnitPrice().multiply(BigDecimal.valueOf(itemReq.getQuantity()));
            totalAmount = totalAmount.add(subtotal);

            OrderItem item = OrderItem.builder()
                    .productId(itemReq.getProductId())
                    .slotNumber(itemReq.getSlotNumber())
                    .quantity(itemReq.getQuantity())
                    .unitPrice(itemReq.getUnitPrice())
                    .subtotal(subtotal)
                    .build();

            order.addItem(item);
        }

        order.setTotalAmount(totalAmount);
        Order savedOrder = orderRepository.save(order);

        return mapToResponse(savedOrder);
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrderById(Long id) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Order not found with id: " + id));
        return mapToResponse(order);
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrderByCode(String orderCode) {
        Order order = orderRepository.findByOrderCode(orderCode)
                .orElseThrow(() -> new RuntimeException("Order not found with code: " + orderCode));
        return mapToResponse(order);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getAllOrders() {
        return orderRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * Registers one result under the order lock. The caller deducts inventory in the same transaction.
     *
     * @return quantity to deduct for a newly confirmed line, or zero
     */
    @Transactional
    public int applyDispenseResult(DispenseResultEvent event) {
        Optional<Order> found = findOrderByReference(event.orderId());
        if (found.isEmpty()) {
            log.warn("No order found for dispense result {}", event.orderId());
            return 0;
        }
        Order order = found.get();
        DispenseStatus current = order.getDispenseStatus();
        if (current == DispenseStatus.COMPLETED || current == DispenseStatus.DISPENSED
                || current == DispenseStatus.REFUNDED || order.getPaymentStatus() != PaymentStatus.SUCCESS) {
            return 0;
        }
        if (!order.getMachineId().equals(event.machineId())) {
            throw new IllegalArgumentException("Dispense result machine does not match the order");
        }
        DispenseStatus target = switch (event.status()) {
            case "DISPENSED" -> DispenseStatus.DISPENSED;
            case "COMPLETED" -> DispenseStatus.COMPLETED;
            case "JAMMED" -> DispenseStatus.JAMMED;
            default -> throw new IllegalArgumentException("Unknown dispense result: " + event.status());
        };

        List<OrderItem> matching = order.getItems().stream()
                .filter(item -> event.slotId().equals(item.getSlotNumber().longValue()))
                .filter(item -> event.lineItemId() == null || event.lineItemId().equals(item.getId()))
                .toList();
        if (matching.size() != 1) {
            throw new IllegalArgumentException("Dispense result must identify one order line");
        }
        OrderItem item = matching.get(0);
        if (item.getDispenseResult() != null) {
            return 0;
        }
        if (event.lineItemId() != null && !item.getQuantity().equals(event.quantity())) {
            throw new IllegalArgumentException("Dispense result quantity does not match the order line");
        }

        item.setDispenseResult(target);
        if (target == DispenseStatus.JAMMED) {
            order.setDispenseStatus(target);
            if (event.refundVoucherCode() != null && order.getRefundVoucherCode() == null) {
                order.setRefundVoucherCode(event.refundVoucherCode());
            }
        } else if (current != DispenseStatus.JAMMED
                && order.getItems().stream().allMatch(line -> line.getDispenseResult() != null)) {
            order.setDispenseStatus(target);
        }
        return target == DispenseStatus.JAMMED ? 0 : item.getQuantity();
    }

    private Optional<Order> findOrderByReference(String reference) {
        if (reference == null || reference.isBlank()) {
            return Optional.empty();
        }
        Optional<Order> byCode = orderRepository.findByOrderCodeForUpdate(reference);
        if (byCode.isPresent() || !reference.chars().allMatch(Character::isDigit)) {
            return byCode;
        }
        try {
            return orderRepository.findByIdForUpdate(Long.parseLong(reference));
        } catch (NumberFormatException exception) {
            return Optional.empty();
        }
    }

    private String generateOrderCode() {
        String dateStr = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        long count = orderRepository.countTodayOrders() + 1;
        return String.format("ORD-%s-%04d", dateStr, count);
    }

    private OrderResponse mapToResponse(Order order) {
        List<OrderItemResponse> itemResponses = order.getItems().stream()
                .map(item -> OrderItemResponse.builder()
                        .id(item.getId())
                        .productId(item.getProductId())
                        .slotNumber(item.getSlotNumber())
                        .quantity(item.getQuantity())
                        .unitPrice(item.getUnitPrice())
                        .subtotal(item.getSubtotal())
                        .build())
                .collect(Collectors.toList());

        return OrderResponse.builder()
                .id(order.getId())
                .orderCode(order.getOrderCode())
                .machineId(order.getMachineId())
                .totalAmount(order.getTotalAmount())
                .paymentMethod(order.getPaymentMethod())
                .paymentStatus(order.getPaymentStatus())
                .dispenseStatus(order.getDispenseStatus())
                .createdAt(order.getCreatedAt())
                .items(itemResponses)
                .refundVoucherCode(order.getRefundVoucherCode())
                .qrCodeUrl(vietQRService.generateQrUrl(order.getOrderCode(), order.getTotalAmount())) // <-- 2. Sinh URL VietQR động ở đây
                .build();
    }
}