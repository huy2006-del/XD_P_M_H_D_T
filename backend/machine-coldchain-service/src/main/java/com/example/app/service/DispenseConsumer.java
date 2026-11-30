
package com.example.app.service;

import com.example.app.config.RabbitMQConfig;
import com.example.app.dto.request.DispenseRequestMessage;
import com.example.app.dto.response.DispenseNotification;
import com.example.app.exception.MotorJammedException;
import com.rabbitmq.client.Channel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Component
public class DispenseConsumer {

    private static final int MAX_RETRIES = 3;
    private static final int MAX_ATTEMPTS = MAX_RETRIES + 1;
    private static final long MOTOR_MIN_MILLIS = 2_000L;
    private static final long MOTOR_MAX_MILLIS = 3_000L;

    private final RabbitTemplate rabbitTemplate;
    private final SimpMessagingTemplate messagingTemplate;
    private final DispenseWorkflowService dispenseWorkflowService;
    private final DispenseResultPublisher dispenseResultPublisher;
    private final RetryPublishFailureSimulator retryPublishFailureSimulator;

    public DispenseConsumer(RabbitTemplate rabbitTemplate,
                            SimpMessagingTemplate messagingTemplate,
                            DispenseWorkflowService dispenseWorkflowService,
                            DispenseResultPublisher dispenseResultPublisher) {
        this(rabbitTemplate, messagingTemplate, dispenseWorkflowService, dispenseResultPublisher,
                new RetryPublishFailureSimulator());
    }

    @Autowired
    public DispenseConsumer(RabbitTemplate rabbitTemplate,
                            SimpMessagingTemplate messagingTemplate,
                            DispenseWorkflowService dispenseWorkflowService,
                            DispenseResultPublisher dispenseResultPublisher,
                            RetryPublishFailureSimulator retryPublishFailureSimulator) {
        this.rabbitTemplate = rabbitTemplate;
        this.messagingTemplate = messagingTemplate;
        this.dispenseWorkflowService = dispenseWorkflowService;
        this.dispenseResultPublisher = dispenseResultPublisher;
        this.retryPublishFailureSimulator = retryPublishFailureSimulator;
    }

    @RabbitListener(
            queues = RabbitMQConfig.DISPENSE_QUEUE,
            containerFactory = "rabbitListenerContainerFactory"
    )
    public void consume(
            DispenseRequestMessage request,
            Channel channel,
            @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag
    ) throws IOException {

        int attempt = request.retryCount() + 1;
        if (request.simulatedAtEpochMs() == null) {
            request = request.withSimulatedAtEpochMs(System.currentTimeMillis());
        }

        try {
            var completed = dispenseWorkflowService.completedNotification(request);
            if (completed.isPresent()) {
                publishCompletion(completed.get());
                channel.basicAck(deliveryTag, false);
                log.info("[DISPENSE RESULT REPUBLISHED] orderId={}, lineItemId={}",
                        request.orderId(), request.lineItemId());
                return;
            }

            // 2. Giả lập động cơ nhả hàng
            log.info(
                    "[MOTOR ROTATING] Đang kích hoạt động cơ Servo "
                            + "quay trục nhả hàng cho đơn: {}, slot: {}...",
                    request.orderId(),
                    request.slotId()
            );

            rotateServo();

            // 3. Giả lập lỗi motor
            if (request.simulateJam()) {
                throw new MotorJammedException(
                        "Motor jam được kích hoạt theo simulateJam."
                );
            }

            dispenseWorkflowService.assertMotorOperational(request);

            // 4. Cảm biến xác nhận trái cây đã được nhả
            log.info(
                    "[SENSOR] Cảm biến hồng ngoại phát hiện trái cây "
                            + "đã rơi vào khay nhận hàng. orderId={}, slot={}",
                    request.orderId(),
                    request.slotId()
            );

            // 5. Cập nhật trạng thái nhả hàng
            long publishedAtEpochMs = System.currentTimeMillis();
            DispenseNotification notification = dispenseWorkflowService.recordDispensed(request)
                    .withTimestamps(request.simulatedAtEpochMs(), publishedAtEpochMs);

            // 6. Gửi WebSocket về Kiosk
            logLatency(notification.machineId(), "DISPENSE_RESULT", notification.simulatedAtEpochMs(),
                    notification.publishedAtEpochMs());
            messagingTemplate.convertAndSend(
                    "/topic/dispense/" + notification.machineId(),
                    notification
            );

            // 7. Phát kết quả nhả hàng
            dispenseResultPublisher.publish(notification);

            log.info(
                    "[DISPENSED] orderId={}, slotId={}, thông báo kiosk: {}",
                    request.orderId(),
                    notification.slotId(),
                    notification.message()
            );

            // 8. Manual ACK
            // Chỉ ACK sau khi xử lý thành công
            channel.basicAck(deliveryTag, false);

            log.info(
                    "[ACK SENT] SUCCESS | orderId={}, deliveryTag={}, "
                            + "message đã được xác nhận với RabbitMQ",
                    request.orderId(),
                    deliveryTag
            );

        } catch (MotorJammedException exception) {

            log.warn(
                    "[WARNING] Phát hiện kẹt cơ học hoặc simulateJam=true! "
                            + "orderId={}, attempt={}/{}",
                    request.orderId(),
                    attempt,
                    MAX_ATTEMPTS
            );

            retryOrDeadLetter(
                    request,
                    channel,
                    deliveryTag,
                    attempt
            );

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            log.error(
                    "[DISPENSE INTERRUPTED] orderId={} được requeue để xử lý lại.",
                    request.orderId(),
                    exception
            );

            channel.basicNack(deliveryTag, false, true);

            log.warn(
                    "[NACK SENT] REQUEUE | correlationId={}, orderId={}, lineItemId={}, attempt={}, deliveryTag={}, requeue=true",
                    request.correlationId(), request.orderId(), request.lineItemId(), attempt(request),
                    deliveryTag
            );
        } catch (AmqpException exception) {
            log.error("[DISPENSE RESULT PUBLISH FAILED] orderId={}, lineItemId={}, requeue=true",
                    request.orderId(), request.lineItemId(), exception);
            channel.basicNack(deliveryTag, false, true);
        } catch (RuntimeException exception) {
            log.error("[DISPENSE PROCESSING FAILED] correlationId={}, orderId={}, lineItemId={}, attempt={}, deliveryTag={}, pushing-to-DLQ",
                    request.correlationId(), request.orderId(), request.lineItemId(), attempt(request), deliveryTag, exception);
            channel.basicNack(deliveryTag, false, false);
            log.warn("[NACK SENT] DEAD LETTER | correlationId={}, orderId={}, lineItemId={}, attempt={}, deliveryTag={}, requeue=false",
                    request.correlationId(), request.orderId(), request.lineItemId(), attempt(request), deliveryTag);
        }
    }

    private void publishCompletion(DispenseNotification notification) {
        dispenseResultPublisher.publish(notification);
        messagingTemplate.convertAndSend("/topic/dispense/" + notification.machineId(), notification);
    }

    /**
     * Giả lập động cơ Servo quay trong khoảng 2–3 giây.
     */
    protected void rotateServo() throws InterruptedException {

        Thread.sleep(
                ThreadLocalRandom.current().nextLong(
                        MOTOR_MIN_MILLIS,
                        MOTOR_MAX_MILLIS + 1
                )
        );
    }

    private int attempt(DispenseRequestMessage request) {
        return request.retryCount() + 1;
    }

    private void logLatency(Long machineId, String eventType, Long simulatedAtEpochMs, Long publishedAtEpochMs) {
        Long simulatorToPublishMs = simulatedAtEpochMs == null || publishedAtEpochMs == null
                ? null : publishedAtEpochMs - simulatedAtEpochMs;
        log.info("[LATENCY BE] machineId={}, eventType={}, simulatorToPublishMs={}ms, simulatedAt={}, publishedAt={}",
                machineId, eventType, simulatorToPublishMs, simulatedAtEpochMs, publishedAtEpochMs);
    }

    /**
     * Retry tối đa 3 lần sau lần thử ban đầu; lần thử thứ tư chuyển message sang DLQ.
     */
    private void retryOrDeadLetter(
            DispenseRequestMessage request,
            Channel channel,
            long deliveryTag,
            int attempt
    ) throws IOException {

        // 9. Quá số lần Retry -> Dead Letter Queue
        if (attempt >= MAX_ATTEMPTS) {

            log.error(
                    "[DISPENSE FAILED] correlationId={}, orderId={}, lineItemId={}, attempt={}, deliveryTag={}, exhausted={} chuyển sang DLQ.",
                    request.correlationId(), request.orderId(), request.lineItemId(), attempt,
                    deliveryTag,
                    MAX_ATTEMPTS
            );

            channel.basicNack(deliveryTag, false, false);

            log.warn(
                    "[NACK SENT] DEAD LETTER | orderId={}, deliveryTag={}, "
                            + "requeue=false",
                    request.orderId(),
                    deliveryTag
            );

            return;
        }

        try {

            // 10. Chờ trước khi Retry
            Thread.sleep(500L * attempt);

            if (retryPublishFailureSimulator.consumeFailure(request.machineId())) {
                throw new AmqpException("Simulated retry publish failure");
            }

            DispenseRequestMessage retry =
                    request.withRetryCount(
                            request.retryCount() + 1
                    );

            // 11. Gửi message Retry vào RabbitMQ
            rabbitTemplate.convertAndSend(
                    RabbitMQConfig.DIRECT_EXCHANGE,
                    RabbitMQConfig.DISPENSE_ROUTING_KEY,
                    retry
            );

            log.info(
                    "[DISPENSE RETRY QUEUED] orderId={}, nextAttempt={}/{}",
                    request.orderId(),
                    attempt + 1,
                    MAX_ATTEMPTS
            );

            // 12. ACK message cũ sau khi gửi Retry
            channel.basicAck(deliveryTag, false);

            log.info(
                    "[ACK SENT] RETRY | orderId={}, deliveryTag={}, "
                            + "nextAttempt={}/{}",
                    request.orderId(),
                    deliveryTag,
                    attempt + 1,
                    MAX_ATTEMPTS
            );

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            channel.basicNack(deliveryTag, false, true);

            log.warn(
                    "[NACK SENT] RETRY INTERRUPTED | "
                            + "orderId={}, deliveryTag={}, requeue=true",
                    request.orderId(),
                    deliveryTag
            );

        } catch (AmqpException exception) {

            log.error(
                    "[RETRY PUBLISH FAILED] orderId={} không publish được Retry; "
                            + "requeue message gốc.",
                    request.orderId(),
                    exception
            );

            channel.basicNack(deliveryTag, false, true);

            log.warn(
                    "[NACK SENT] RETRY PUBLISH FAILED | "
                            + "orderId={}, deliveryTag={}, requeue=true",
                    request.orderId(),
                    deliveryTag
            );
        }
    }
}
