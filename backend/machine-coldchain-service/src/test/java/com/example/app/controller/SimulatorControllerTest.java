package com.example.app.controller;

import com.example.app.dto.request.SimulatorModeRequest;
import com.example.app.dto.response.TemperatureLogResponse;
import com.example.app.entity.ConnectionStatus;
import com.example.app.entity.DoorStatus;
import com.example.app.entity.SensorStatus;
import com.example.app.entity.SimulationMode;
import com.example.app.service.TelemetryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SimulatorControllerTest {

    @Mock
    private TelemetryService telemetryService;
    @InjectMocks
    private SimulatorController controller;

    @Test
    void modeEndpointReturnsTelemetryGeneratedImmediately() {
        SimulatorModeRequest request = new SimulatorModeRequest(SimulationMode.DOOR_OPEN, null, null, true);
        TemperatureLogResponse response = new TemperatureLogResponse(1L, 7L, 9.0, 85.0,
                DoorStatus.OPEN, ConnectionStatus.ONLINE, SensorStatus.OK, null, LocalDateTime.now(), true);
        when(telemetryService.setSimulationMode(7L, request)).thenReturn(response);

        var result = controller.setMode(7L, request);

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertEquals(response, result.getBody());
        verify(telemetryService).setSimulationMode(7L, request);
    }

    @Test
    void omittedTriggerNowDefaultsToTrue() {
        assertEquals(true, new SimulatorModeRequest(SimulationMode.NORMAL, null, null, null).triggerNow());
    }

    @Test
    void legacyTemperatureSpikeEndpointStillDelegatesToTelemetryService() {
        TemperatureLogResponse response = new TemperatureLogResponse(1L, 7L, 13.0, 85.0,
                LocalDateTime.now());
        when(telemetryService.recordTemperature(7L, 13.0, 85.0)).thenReturn(response);

        var result = controller.createTemperatureSpike(7L, 13.0);

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertEquals(response, result.getBody());
        verify(telemetryService).recordTemperature(7L, 13.0, 85.0);
    }
}
