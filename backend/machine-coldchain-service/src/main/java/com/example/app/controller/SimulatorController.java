package com.example.app.controller;

import com.example.app.dto.request.SimulatorModeRequest;
import com.example.app.dto.response.TemperatureLogResponse;
import com.example.app.entity.SimulationMode;
import com.example.app.service.TelemetryService;
import com.example.app.service.RetryPublishFailureSimulator;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping("/api/v1/simulator/machines/{machineId}")
public class SimulatorController {

    private static final double SPIKE_HUMIDITY = 85.0;

    private final TelemetryService telemetryService;
    private final RetryPublishFailureSimulator retryPublishFailureSimulator;

    @PostMapping("/mode")
    public ResponseEntity<TemperatureLogResponse> setMode(
            @PathVariable Long machineId,
            @Valid @RequestBody SimulatorModeRequest request
    ) {
        TemperatureLogResponse response = telemetryService.setSimulationMode(machineId, request);
        return response == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(response);
    }

    @PostMapping("/door-open")
    public ResponseEntity<TemperatureLogResponse> openDoor(@PathVariable Long machineId) {
        return setMode(machineId, new SimulatorModeRequest(SimulationMode.DOOR_OPEN, null, null, true));
    }

    @PostMapping("/sensor-error")
    public ResponseEntity<TemperatureLogResponse> simulateSensorError(@PathVariable Long machineId) {
        return setMode(machineId, new SimulatorModeRequest(SimulationMode.SENSOR_ERROR, null, null, true));
    }

    @PostMapping("/reset")
    public ResponseEntity<TemperatureLogResponse> reset(@PathVariable Long machineId) {
        return setMode(machineId, new SimulatorModeRequest(SimulationMode.NORMAL, null, null, true));
    }

    @PostMapping({"/temperature-spike", "/temp-spike"})
    public ResponseEntity<TemperatureLogResponse> createTemperatureSpike(
            @PathVariable Long machineId,
            @RequestParam @DecimalMin("-50.0") @DecimalMax("100.0") double temp
    ) {
        return ResponseEntity.ok(telemetryService.recordTemperature(
                machineId, temp, SPIKE_HUMIDITY
        ));
    }

    @PostMapping("/toggle-power")
    public ResponseEntity<Void> togglePower(@PathVariable Long machineId) {
        telemetryService.togglePower(machineId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/fail-next-retry-publish")
    public ResponseEntity<Void> failNextRetryPublish(
            @PathVariable Long machineId,
            @RequestParam(defaultValue = "1") int count
    ) {
        retryPublishFailureSimulator.scheduleFailure(machineId.toString(), count);
        return ResponseEntity.ok().build();
    }
}
