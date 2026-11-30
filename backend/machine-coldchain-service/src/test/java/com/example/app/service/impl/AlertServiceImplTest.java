package com.example.app.service.impl;

import com.example.app.client.AuditLogClient;
import com.example.app.entity.Alert;
import com.example.app.entity.AlertSeverity;
import com.example.app.entity.AlertStatus;
import com.example.app.entity.AlertType;
import com.example.app.entity.ConnectionStatus;
import com.example.app.entity.DoorStatus;
import com.example.app.entity.MachineStatus;
import com.example.app.entity.SensorStatus;
import com.example.app.entity.TemperatureLog;
import com.example.app.entity.VendingMachine;
import com.example.app.dto.response.AlertResponse;
import com.example.app.repository.AlertRepository;
import com.example.app.repository.VendingMachineRepository;
import com.example.app.service.MachineStatusPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AlertServiceImplTest {

    @Mock private AlertRepository alertRepository;
    @Mock private VendingMachineRepository vendingMachineRepository;
    @Mock private SimpMessagingTemplate messagingTemplate;
    @Mock private AuditLogClient auditLogClient;
    @Mock private MachineStatusPublisher machineStatusPublisher;
    @Mock private VendingMachine machine;

    private AlertServiceImpl alertService;
    private final Map<AlertType, Alert> alerts = new EnumMap<>(AlertType.class);
    private final AtomicReference<MachineStatus> machineStatus = new AtomicReference<>(MachineStatus.ONLINE);

    @BeforeEach
    void setUp() {
        alerts.clear();
        machineStatus.set(MachineStatus.ONLINE);
        alertService = new AlertServiceImpl(alertRepository, vendingMachineRepository, messagingTemplate,
                auditLogClient, machineStatusPublisher);
        org.mockito.Mockito.lenient().when(machine.getId()).thenReturn(41L);
        org.mockito.Mockito.lenient().when(machine.getSerialNumber()).thenReturn("FV-HCM-041");
        org.mockito.Mockito.lenient().when(machine.getTempMinThreshold()).thenReturn(new BigDecimal("2.00"));
        org.mockito.Mockito.lenient().when(machine.getTempMaxThreshold()).thenReturn(new BigDecimal("8.00"));
        org.mockito.Mockito.lenient().when(machine.getStatus()).thenAnswer(invocation -> machineStatus.get());
        org.mockito.Mockito.lenient().doAnswer(invocation -> {
            machineStatus.set(invocation.getArgument(0));
            return null;
        }).when(machine).changeStatus(any(MachineStatus.class));
        org.mockito.Mockito.lenient().when(alertRepository.findFirstByMachineIdAndAlertTypeAndStatusNotOrderByCreatedAtDesc(
                eq(41L), any(AlertType.class), eq(AlertStatus.RESOLVED)))
                .thenAnswer(invocation -> Optional.ofNullable(alerts.get(invocation.getArgument(1))));
        org.mockito.Mockito.lenient().when(alertRepository.save(any(Alert.class))).thenAnswer(invocation -> {
            Alert alert = invocation.getArgument(0);
            alerts.put(alert.getAlertType(), alert);
            return alert;
        });
        org.mockito.Mockito.lenient().when(vendingMachineRepository.save(machine)).thenReturn(machine);
    }

    @Test
    void repeatedTemperatureViolationsReuseAlertAndEscalateAfterThreeCycles() {
        alertService.evaluateTemperature(machine, 9.0, false);
        alertService.evaluateTemperature(machine, 9.5, false);
        assertEquals(AlertSeverity.WARNING, alerts.get(AlertType.TEMP_HIGH).getSeverity());
        verify(messagingTemplate, times(1)).convertAndSend(eq("/topic/alerts"), any(Object.class));

        alertService.evaluateTemperature(machine, 10.0, false);

        assertEquals(AlertSeverity.CRITICAL, alerts.get(AlertType.TEMP_HIGH).getSeverity());
        assertEquals(MachineStatus.OUT_OF_ORDER, machineStatus.get());
        verify(alertRepository, times(3)).save(any(Alert.class));
        verify(messagingTemplate, times(2)).convertAndSend(eq("/topic/alerts"), any(Object.class));
        verify(machineStatusPublisher).publish(machine, null);
    }

    @Test
    void emergencyTemperatureImmediatelyCreatesCriticalAlert() {
        alertService.evaluateTemperature(machine, 13.0, true);

        assertEquals(AlertSeverity.CRITICAL, alerts.get(AlertType.TEMP_HIGH).getSeverity());
        assertEquals(MachineStatus.OUT_OF_ORDER, machineStatus.get());
        verify(vendingMachineRepository).save(machine);
    }

    @Test
    void threeConsecutiveDoorOpenLogsEscalateSingleAlert() {
        for (int i = 0; i < 3; i++) {
            alertService.evaluateTelemetry(machine, telemetry(5.0, DoorStatus.OPEN,
                    ConnectionStatus.ONLINE, SensorStatus.OK), false);
        }

        assertEquals(AlertSeverity.CRITICAL, alerts.get(AlertType.DOOR_AJAR).getSeverity());
        verify(alertRepository, times(3)).save(any(Alert.class));
        verify(messagingTemplate, times(2)).convertAndSend(eq("/topic/alerts"), any(Object.class));
        assertEquals(MachineStatus.OUT_OF_ORDER, machineStatus.get());
    }

    @Test
    void sensorErrorCreatesCriticalAlertAndLocksMachine() {
        alertService.evaluateTelemetry(machine, telemetry(-999.0, DoorStatus.CLOSED,
                ConnectionStatus.ONLINE, SensorStatus.ERROR), false);

        assertEquals(AlertSeverity.CRITICAL, alerts.get(AlertType.SENSOR_ERROR).getSeverity());
        assertEquals(MachineStatus.OUT_OF_ORDER, machineStatus.get());
        verify(alertRepository, never()).findFirstByMachineIdAndAlertTypeAndStatusNotOrderByCreatedAtDesc(
                41L, AlertType.TEMP_HIGH, AlertStatus.RESOLVED);
    }

    @Test
    void heartbeatTimeoutMarksMachineOfflineAndPublishesItsStatus() {
        alertService.evaluateOffline(machine, 1_234L);

        assertEquals(AlertSeverity.CRITICAL, alerts.get(AlertType.OFFLINE).getSeverity());
        assertEquals(MachineStatus.OFFLINE, machineStatus.get());
        verify(machineStatusPublisher).publish(machine, 1_234L);
        ArgumentCaptor<AlertResponse> alertCaptor = ArgumentCaptor.forClass(AlertResponse.class);
        verify(messagingTemplate).convertAndSend(eq("/topic/alerts"), alertCaptor.capture());
        assertEquals(1_234L, alertCaptor.getValue().simulatedAtEpochMs());
        assertNotNull(alertCaptor.getValue().publishedAtEpochMs());
    }

    @Test
    void closedDoorResetsOpenCounter() {
        alertService.evaluateTelemetry(machine, telemetry(5.0, DoorStatus.OPEN,
                ConnectionStatus.ONLINE, SensorStatus.OK), false);
        alertService.evaluateTelemetry(machine, telemetry(5.0, DoorStatus.CLOSED,
                ConnectionStatus.ONLINE, SensorStatus.OK), false);
        alertService.evaluateTelemetry(machine, telemetry(5.0, DoorStatus.OPEN,
                ConnectionStatus.ONLINE, SensorStatus.OK), false);

        assertEquals(AlertSeverity.WARNING, alerts.get(AlertType.DOOR_AJAR).getSeverity());
        verify(messagingTemplate, times(1)).convertAndSend(eq("/topic/alerts"), any(Object.class));
    }

    private TemperatureLog telemetry(double temperature, DoorStatus doorStatus,
                                     ConnectionStatus connectionStatus, SensorStatus sensorStatus) {
        return new TemperatureLog(machine, temperature, 85.0, doorStatus, connectionStatus,
                sensorStatus, null, LocalDateTime.now());
    }
}
