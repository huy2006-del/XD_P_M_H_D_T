package com.example.app.service.impl;

import com.example.app.client.AuditLogClient;
import com.example.app.entity.Location;
import com.example.app.entity.MachineStatus;
import com.example.app.entity.VendingMachine;
import com.example.app.exception.BusinessRuleException;
import com.example.app.repository.LocationRepository;
import com.example.app.repository.TemperatureLogRepository;
import com.example.app.repository.VendingMachineRepository;
import com.example.app.service.MachineStatusPublisher;
import com.example.app.service.TelemetryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VendingMachineServiceImplTest {

    @Mock private VendingMachineRepository machineRepository;
    @Mock private LocationRepository locationRepository;
    @Mock private TemperatureLogRepository temperatureLogRepository;
    @Mock private AuditLogClient auditLogClient;
    @Mock private TelemetryService telemetryService;
    @Mock private MachineStatusPublisher machineStatusPublisher;

    private VendingMachineServiceImpl service;
    private VendingMachine machine;

    @BeforeEach
    void setUp() {
        service = new VendingMachineServiceImpl(machineRepository, locationRepository, temperatureLogRepository,
                auditLogClient, telemetryService, machineStatusPublisher);
        machine = new VendingMachine("FV-TEST-1", "Test machine", "Model",
                new Location("Test", "Address", "City", null, null), "1");
        ReflectionTestUtils.setField(machine, "id", 1L);
        machine.changeStatus(MachineStatus.OUT_OF_ORDER);
        when(machineRepository.findById(1L)).thenReturn(Optional.of(machine));
        org.mockito.Mockito.lenient().when(machineRepository.save(machine)).thenReturn(machine);
        org.mockito.Mockito.lenient().when(temperatureLogRepository.findTopByMachineIdOrderByRecordedAtDescIdDesc(1L))
                .thenReturn(Optional.empty());
    }

    @Test
    void stableMachineCanRecoverAndPublishesStatusAndAudit() {
        var response = service.updateStatus(1L, MachineStatus.ONLINE);

        assertEquals(MachineStatus.ONLINE.name(), response.status());
        org.junit.jupiter.api.Assertions.assertNotNull(machine.getLastPingAt());
        verify(telemetryService).assertRecoveryReady(machine);
        verify(machineStatusPublisher).publish(machine);
        verify(auditLogClient).recordAuditLog(org.mockito.ArgumentMatchers.argThat(event ->
                event.action().equals("MACHINE_RECOVERED")));
    }

    @Test
    void blockedRecoveryDoesNotChangeOrPublishMachineStatus() {
        org.mockito.Mockito.doThrow(new BusinessRuleException("still unsafe"))
                .when(telemetryService).assertRecoveryReady(machine);

        assertThrows(BusinessRuleException.class, () -> service.updateStatus(1L, MachineStatus.ONLINE));

        assertEquals(MachineStatus.OUT_OF_ORDER, machine.getStatus());
        verify(machineRepository, never()).save(machine);
        verify(machineStatusPublisher, never()).publish(machine);
        verify(auditLogClient, never()).recordAuditLog(org.mockito.ArgumentMatchers.any());
    }
}
