package com.example.app.service.impl;

import com.example.app.dto.request.SimulatorModeRequest;
import com.example.app.dto.response.TemperatureLogResponse;
import com.example.app.entity.ConnectionStatus;
import com.example.app.entity.DoorStatus;
import com.example.app.entity.Location;
import com.example.app.entity.MachineStatus;
import com.example.app.entity.SensorStatus;
import com.example.app.entity.SimulationMode;
import com.example.app.entity.TemperatureLog;
import com.example.app.entity.VendingMachine;
import com.example.app.repository.TemperatureLogRepository;
import com.example.app.repository.AlertRepository;
import com.example.app.repository.VendingMachineRepository;
import com.example.app.service.AlertService;
import com.example.app.service.MachineStatusPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TelemetryServiceImplTest {

    @Mock
    private VendingMachineRepository machineRepository;
    @Mock
    private TemperatureLogRepository logRepository;
    @Mock
    private AlertService alertService;
    @Mock
    private AlertRepository alertRepository;
    @Mock
    private MachineStatusPublisher machineStatusPublisher;
    @Mock
    private SimpMessagingTemplate messagingTemplate;

    private TelemetryServiceImpl telemetryService;
    private VendingMachine machine;

    @BeforeEach
    void setUp() {
        telemetryService = new TelemetryServiceImpl(machineRepository, logRepository, alertService, messagingTemplate,
                alertRepository, machineStatusPublisher);
        machine = spy(new VendingMachine("FV-TEST-1", "Test machine", "Model",
                new Location("Test", "Address", "City", null, null), "1"));
        ReflectionTestUtils.setField(machine, "id", 1L);
        lenient().when(machineRepository.findById(1L)).thenReturn(Optional.of(machine));
        lenient().when(logRepository.save(any(TemperatureLog.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(logRepository.findTopByMachineIdOrderByRecordedAtDescIdDesc(1L))
                .thenReturn(Optional.empty());
    }

    @Test
    void recordsExplicitHighTemperatureWithTemperatureAndDoorTelemetry() {
        TemperatureLogResponse response = telemetryService.setSimulationMode(1L,
                new SimulatorModeRequest(SimulationMode.TEMP_HIGH, 13.5, 86.0, true));

        assertEquals(13.5, response.temperature());
        assertEquals(86.0, response.humidity());
        assertEquals(DoorStatus.CLOSED, response.doorStatus());
        assertEquals(ConnectionStatus.ONLINE, response.connectionStatus());
        assertEquals(SensorStatus.OK, response.sensorStatus());
        verify(messagingTemplate).convertAndSend("/topic/telemetry/1", response);
    }

    @Test
    void doorOpenModePersistsOpenState() {
        TemperatureLogResponse response = telemetryService.setSimulationMode(1L,
                new SimulatorModeRequest(SimulationMode.DOOR_OPEN, null, null, true));

        assertEquals(DoorStatus.OPEN, response.doorStatus());
        assertEquals(true, response.doorOpen());
        assertEquals(9.0, response.temperature());
    }

    @Test
    void sensorErrorUsesSentinelAndDoesNotTriggerTemperatureAlert() {
        TemperatureLogResponse response = telemetryService.setSimulationMode(1L,
                new SimulatorModeRequest(SimulationMode.SENSOR_ERROR, null, null, true));

        assertEquals(-999.0, response.temperature());
        assertEquals(SensorStatus.ERROR, response.sensorStatus());
        assertNotNull(response.sensorError());
        verify(alertService, never()).evaluateTemperature(any(), anyDouble(), anyBoolean());
    }

    @Test
    void offlineModeDoesNotUpdateMachineHeartbeat() {
        telemetryService.setSimulationMode(1L, new SimulatorModeRequest(SimulationMode.OFFLINE, null, null, true));

        assertEquals(MachineStatus.OFFLINE, machine.getStatus());
        verify(machineRepository).save(machine);
        verify(machine, never()).updateLastPingAt(any());
        ArgumentCaptor<TemperatureLog> logCaptor = ArgumentCaptor.forClass(TemperatureLog.class);
        verify(logRepository).save(logCaptor.capture());
        assertEquals(ConnectionStatus.OFFLINE, logCaptor.getValue().getConnectionStatus());
    }

    @Test
    void schedulerDoesNotUpdateHeartbeatForOfflineMachine() {
        telemetryService.setSimulationMode(1L,
                new SimulatorModeRequest(SimulationMode.OFFLINE, null, null, false));
        when(machineRepository.findByStatus(MachineStatus.ONLINE)).thenReturn(List.of());

        telemetryService.captureOnlineMachines();

        verify(machine, never()).updateLastPingAt(any());
    }

    @Test
    void scheduledLoopUsesSelectedModeForOnlineMachines() {
        telemetryService.setSimulationMode(1L,
                new SimulatorModeRequest(SimulationMode.TEMP_HIGH, null, null, false));
        when(machineRepository.findByStatus(MachineStatus.ONLINE)).thenReturn(List.of(machine));

        telemetryService.captureOnlineMachines();

        ArgumentCaptor<TemperatureLog> logCaptor = ArgumentCaptor.forClass(TemperatureLog.class);
        verify(logRepository).save(logCaptor.capture());
        assertEquals(true, logCaptor.getValue().getTemperature() >= 11.0
                && logCaptor.getValue().getTemperature() < 14.0);
        assertEquals(MachineStatus.ONLINE, machine.getStatus());
    }

    @Test
    void recoveryIsBlockedWhileAnAlertIsUnresolved() {
        when(alertRepository.existsByMachineIdAndStatusNot(1L,
                com.example.app.entity.AlertStatus.RESOLVED)).thenReturn(true);

        assertThrows(com.example.app.exception.BusinessRuleException.class,
                () -> telemetryService.assertRecoveryReady(machine));
    }

    @Test
    void recoveryIsBlockedWhileSimulatorRemainsInFaultMode() {
        telemetryService.setSimulationMode(1L,
                new SimulatorModeRequest(SimulationMode.TEMP_HIGH, null, null, false));
        when(alertRepository.existsByMachineIdAndStatusNot(1L,
                com.example.app.entity.AlertStatus.RESOLVED)).thenReturn(false);

        assertThrows(com.example.app.exception.BusinessRuleException.class,
                () -> telemetryService.assertRecoveryReady(machine));
    }

    @Test
    void recoveryIsBlockedUntilLatestTelemetryIsStable() {
        when(alertRepository.existsByMachineIdAndStatusNot(1L,
                com.example.app.entity.AlertStatus.RESOLVED)).thenReturn(false);
        when(logRepository.findTopByMachineIdOrderByRecordedAtDescIdDesc(1L)).thenReturn(Optional.of(
                new TemperatureLog(machine, 13.0, 85.0, DoorStatus.CLOSED,
                        ConnectionStatus.ONLINE, SensorStatus.OK, null, java.time.LocalDateTime.now())));

        assertThrows(com.example.app.exception.BusinessRuleException.class,
                () -> telemetryService.assertRecoveryReady(machine));
    }

    @Test
    void recoveryPassesWhenNoAlertsSimulatorNormalAndTelemetryIsStable() {
        when(alertRepository.existsByMachineIdAndStatusNot(1L,
                com.example.app.entity.AlertStatus.RESOLVED)).thenReturn(false);
        when(logRepository.findTopByMachineIdOrderByRecordedAtDescIdDesc(1L)).thenReturn(Optional.of(
                new TemperatureLog(machine, 5.0, 85.0, DoorStatus.CLOSED,
                        ConnectionStatus.ONLINE, SensorStatus.OK, null, java.time.LocalDateTime.now())));

        telemetryService.assertRecoveryReady(machine);
    }

    @Test
    void recoveryPassesForOfflineMachineWhenLatestLogHasValidTemperatureAndClosedDoor() {
        machine.changeStatus(MachineStatus.OFFLINE);
        when(alertRepository.existsByMachineIdAndStatusNot(1L,
                com.example.app.entity.AlertStatus.RESOLVED)).thenReturn(false);
        when(logRepository.findTopByMachineIdOrderByRecordedAtDescIdDesc(1L)).thenReturn(Optional.of(
                new TemperatureLog(machine, 4.2, 85.0, DoorStatus.CLOSED,
                        ConnectionStatus.OFFLINE, SensorStatus.OK, null, java.time.LocalDateTime.now())));

        telemetryService.assertRecoveryReady(machine);
    }
}
