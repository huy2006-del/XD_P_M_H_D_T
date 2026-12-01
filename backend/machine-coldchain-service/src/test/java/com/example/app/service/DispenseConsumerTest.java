package com.example.app.service;

import com.example.app.config.RabbitMQConfig;
import com.example.app.dto.request.DispenseRequestMessage;
import com.example.app.dto.response.DispenseNotification;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import com.example.app.exception.MotorJammedException;
import org.springframework.amqp.AmqpException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DispenseConsumerTest {

    @Mock
    private RabbitTemplate rabbitTemplate;
    @Mock
    private SimpMessagingTemplate messagingTemplate;
    @Mock
    private DispenseWorkflowService dispenseWorkflowService;
    @Mock
    private DispenseResultPublisher dispenseResultPublisher;
    @Mock
    private Channel channel;

    private DispenseConsumer dispenseConsumer;

    @BeforeEach
    void setUp() {
        dispenseConsumer = new DispenseConsumer(
                rabbitTemplate, messagingTemplate, dispenseWorkflowService, dispenseResultPublisher) {
            @Override
            protected void rotateServo() {
                // bỏ qua thời gian quay 2-3 giây trong unit test
            }
        };
    }

    @Test
    void retriesJamAndAcknowledgesOriginalAfterRetryIsPublished() throws Exception {
        DispenseRequestMessage request = new DispenseRequestMessage("ORD-1", "12", "A1", true);
        when(dispenseWorkflowService.completedNotification(any(DispenseRequestMessage.class)))
                .thenReturn(Optional.empty());

        assertDoesNotThrow(() -> dispenseConsumer.consume(request, channel, 71L));

        ArgumentCaptor<DispenseRequestMessage> retryCaptor = ArgumentCaptor.forClass(DispenseRequestMessage.class);
        verify(rabbitTemplate).convertAndSend(
                eq(RabbitMQConfig.DIRECT_EXCHANGE),
                eq(RabbitMQConfig.DISPENSE_ROUTING_KEY),
                retryCaptor.capture());
        assertEquals(1, retryCaptor.getValue().retryCount());
        assertNotNull(retryCaptor.getValue().simulatedAtEpochMs());
        verify(channel).basicAck(71L, false);
        verifyNoInteractions(messagingTemplate);
    }

    @Test
    void deadLettersAfterThreeRetries() throws Exception {
        DispenseRequestMessage request = new DispenseRequestMessage("ORD-2", "12", "A1", true, 3);
        when(dispenseWorkflowService.completedNotification(any(DispenseRequestMessage.class)))
                .thenReturn(Optional.empty());

        assertDoesNotThrow(() -> dispenseConsumer.consume(request, channel, 72L));

        verify(channel).basicNack(72L, false, false);
        verifyNoInteractions(rabbitTemplate, messagingTemplate);
    }

    @Test
    void successfulDispensePersistsOutcomeNotifiesKioskAndAcknowledges() throws Exception {
        DispenseRequestMessage request = new DispenseRequestMessage("ORD-3", "12", "A1", false);
        DispenseNotification notification = new DispenseNotification(
                "ORD-3", 12L, 3L, "DISPENSED", "Nhả hàng thành công, mời nhận trái cây.", null, null);
        when(dispenseWorkflowService.completedNotification(any(DispenseRequestMessage.class)))
                .thenReturn(Optional.empty());
        when(dispenseWorkflowService.recordDispensed(any(DispenseRequestMessage.class))).thenReturn(notification);

        assertDoesNotThrow(() -> dispenseConsumer.consume(request, channel, 73L));

        ArgumentCaptor<DispenseNotification> notificationCaptor = ArgumentCaptor.forClass(DispenseNotification.class);
        verify(messagingTemplate).convertAndSend(eq("/topic/dispense/12"), notificationCaptor.capture());
        DispenseNotification publishedNotification = notificationCaptor.getValue();
        assertEquals("DISPENSED", publishedNotification.status());
        assertNotNull(publishedNotification.simulatedAtEpochMs());
        assertNotNull(publishedNotification.publishedAtEpochMs());
        verify(dispenseResultPublisher).publish(publishedNotification);
        verify(channel).basicAck(73L, false);
    }

    @Test
    void faultyMachineOrSlotIsTreatedAsMotorJamAndRetried() throws Exception {
        DispenseRequestMessage request = new DispenseRequestMessage("ORD-5", "12", "A1", false);
        when(dispenseWorkflowService.completedNotification(any(DispenseRequestMessage.class)))
                .thenReturn(Optional.empty());
        doThrow(new MotorJammedException("Máy đang OUT_OF_ORDER"))
                .when(dispenseWorkflowService).assertMotorOperational(any(DispenseRequestMessage.class));

        assertDoesNotThrow(() -> dispenseConsumer.consume(request, channel, 75L));

        ArgumentCaptor<DispenseRequestMessage> retryCaptor = ArgumentCaptor.forClass(DispenseRequestMessage.class);
        verify(rabbitTemplate).convertAndSend(
                eq(RabbitMQConfig.DIRECT_EXCHANGE),
                eq(RabbitMQConfig.DISPENSE_ROUTING_KEY),
                retryCaptor.capture());
        assertEquals(1, retryCaptor.getValue().retryCount());
        assertNotNull(retryCaptor.getValue().simulatedAtEpochMs());
        verify(channel).basicAck(75L, false);
        verifyNoInteractions(messagingTemplate, dispenseResultPublisher);
    }

    @Test
    void duplicateOrderIsAcknowledgedWithoutActuatingAgain() throws Exception {
        DispenseRequestMessage request = new DispenseRequestMessage("ORD-4", "12", "A1", false);
        DispenseNotification notification = new DispenseNotification(
                "ORD-4", 12L, 3L, "DISPENSED", "Nhả hàng thành công, mời nhận trái cây.", null, null);
        when(dispenseWorkflowService.completedNotification(any(DispenseRequestMessage.class)))
                .thenReturn(Optional.of(notification));

        assertDoesNotThrow(() -> dispenseConsumer.consume(request, channel, 74L));

        verify(dispenseResultPublisher).publish(notification);
        verify(messagingTemplate).convertAndSend("/topic/dispense/12", notification);
        verify(channel).basicAck(74L, false);
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void retryPublishFailureNacksOriginalForRequeue() throws Exception {
        DispenseRequestMessage request = new DispenseRequestMessage("ORD-6", "12", "A1", true);
        when(dispenseWorkflowService.completedNotification(any(DispenseRequestMessage.class)))
                .thenReturn(Optional.empty());
        doThrow(new AmqpException("publish failed")).when(rabbitTemplate).convertAndSend(
                eq(RabbitMQConfig.DIRECT_EXCHANGE),
                eq(RabbitMQConfig.DISPENSE_ROUTING_KEY),
                (Object) any());

        assertDoesNotThrow(() -> dispenseConsumer.consume(request, channel, 76L));

        verify(channel).basicNack(76L, false, true);
        verify(channel, never()).basicAck(76L, false);
    }
}
