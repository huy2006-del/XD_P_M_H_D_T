package com.example.app.listener;

import com.example.app.config.RabbitConfig;
import com.example.app.dto.DispenseResultEvent;
import com.example.app.service.InventoryService;
import com.example.app.service.OrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
@RequiredArgsConstructor
public class DispenseResultListener {

    private final OrderService orderService;
    private final InventoryService inventoryService;

    @Transactional
    @RabbitListener(queues = RabbitConfig.DISPENSE_RESULT_QUEUE)
    public void onDispenseResult(DispenseResultEvent event) {
        int quantity = orderService.applyDispenseResult(event);
        if (quantity > 0) {
            inventoryService.deductConfirmedDispense(event.slotId(), quantity);
            log.info("[STOCK DEDUCTED] correlationId={}, orderCode={}, slotId={}, quantity={}",
                    event.correlationId(), event.orderId(), event.slotId(), quantity);
        }
    }
}
