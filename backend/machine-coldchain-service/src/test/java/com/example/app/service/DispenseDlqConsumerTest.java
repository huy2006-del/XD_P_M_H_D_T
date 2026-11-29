package com.example.app.service;

import com.example.app.dto.request.DispenseRequestMessage;
import com.example.app.dto.response.AlertResponse;
import com.example.app.dto.response.DispenseFailureResult;
import com.example.app.dto.response.DispenseNotification;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DispenseDlqConsumerTest {
    @Mock private DispenseWorkflowService dispenseWorkflowService;
    @Mock private SimpMessagingTemplate messagingTemplate;
    @Mock private DispenseResultPublisher dispenseResultPublisher;
    @Mock private Channel channel;
    @InjectMocks private DispenseDlqConsumer consumer;

    @Test
    void thirdJamCreatesVoucherAndAcknowledgesDlqMessage() throws Exception {
        DispenseRequestMessage request = new DispenseRequestMessage(
                "ORD-9", "12", "A1", true, 2, "event-9", 91L, 2, "DISPENSING");
        DispenseNotification notification = new DispenseNotification(
                "ORD-9", 12L, 3L, "JAMMED", "kẹt", "VOUCHER-9", 100,
                "event-9", 91L, 2, "CORR-9");
        AlertResponse alert = org.mockito.Mockito.mock(AlertResponse.class);
        when(dispenseWorkflowService.recordTerminalJam(request))
                .thenReturn(new DispenseFailureResult(notification, alert));

        consumer.handleDeadLetter(request, channel, 99L);

        verify(dispenseResultPublisher).publish(notification);
        verify(channel).basicAck(99L, false);
    }
}
