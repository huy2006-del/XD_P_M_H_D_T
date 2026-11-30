package com.example.app.service;

import com.example.app.config.RabbitMQConfig;
import com.example.app.dto.request.DispenseRequestMessage;
import com.example.app.dto.response.DispenseFailureResult;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Slf4j
@Component
@RequiredArgsConstructor
public class DispenseDlqConsumer {

    private final DispenseWorkflowService dispenseWorkflowService;
    private final SimpMessagingTemplate messagingTemplate;
    private final DispenseResultPublisher dispenseResultPublisher;

    @RabbitListener(queues = RabbitMQConfig.DEAD_LETTER_QUEUE,
            containerFactory = "rabbitListenerContainerFactory")
    public void handleDeadLetter(DispenseRequestMessage request, Channel channel,
                                 @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws IOException {
        try {
            DispenseFailureResult result = dispenseWorkflowService.recordTerminalJam(request);
            long dispensePublishedAtEpochMs = System.currentTimeMillis();
            var notification = result.notification().withTimestamps(
                    request.simulatedAtEpochMs(), dispensePublishedAtEpochMs);
            int attempt = request.retryCount() + 1;
            log.error("[DLQ TRIGGERED] correlationId={}, orderId={}, lineItemId={}, attempt={}, deliveryTag={}, status=JAMMED, refundVoucherCode={}",
                    request.correlationId(), request.orderId(), request.lineItemId(), attempt,
                    deliveryTag, notification.refundVoucherCode());
            log.warn("[SLOT MAINTENANCE] machineId={}, slotId={} chuyển sang MAINTENANCE.",
                    notification.machineId(), notification.slotId());
            log.info("Đã hoàn trả Voucher cho khách hàng! orderId={}, voucher={}, refund={} percent.",
                    request.orderId(), notification.refundVoucherCode(), notification.refundPercent());

            String destination = "/topic/dispense/" + notification.machineId();
            logLatency(notification.machineId(), "DISPENSE_RESULT", notification.simulatedAtEpochMs(),
                    notification.publishedAtEpochMs());
            messagingTemplate.convertAndSend(destination, notification);
            long alertPublishedAtEpochMs = System.currentTimeMillis();
            var alert = result.alert().withTimestamps(
                    request.simulatedAtEpochMs(), alertPublishedAtEpochMs);
            logLatency(alert.machineId(), "ALERT_MOTOR_JAM", alert.simulatedAtEpochMs(),
                    alert.publishedAtEpochMs());
            messagingTemplate.convertAndSend("/topic/alerts", alert);
            messagingTemplate.convertAndSend("/topic/kiosk-admin", notification);
            dispenseResultPublisher.publish(notification);
            channel.basicAck(deliveryTag, false);
            log.info("[ACK SENT] DLQ PROCESSED | correlationId={}, orderId={}, lineItemId={}, attempt={}, deliveryTag={}, status=JAMMED",
                    request.correlationId(), request.orderId(), request.lineItemId(), attempt,
                    deliveryTag);
        } catch (RuntimeException exception) {
            log.error("[DLQ PROCESSING FAILED] correlationId={}, orderId={}, lineItemId={}, attempt={}, deliveryTag={}, requeue=true",
                    request.correlationId(), request.orderId(), request.lineItemId(),
                    request.retryCount() + 1, deliveryTag, exception);
            channel.basicNack(deliveryTag, false, true);
        }
    }

    private void logLatency(Long machineId, String eventType, Long simulatedAtEpochMs, Long publishedAtEpochMs) {
        Long simulatorToPublishMs = simulatedAtEpochMs == null || publishedAtEpochMs == null
                ? null : publishedAtEpochMs - simulatedAtEpochMs;
        log.info("[LATENCY BE] machineId={}, eventType={}, simulatorToPublishMs={}ms, simulatedAt={}, publishedAt={}",
                machineId, eventType, simulatorToPublishMs, simulatedAtEpochMs, publishedAtEpochMs);
    }
}
