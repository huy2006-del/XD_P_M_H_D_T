package com.example.app.dto.response;

import com.example.app.entity.ConnectionStatus;
import com.example.app.entity.DoorStatus;
import com.example.app.entity.SensorStatus;
import com.example.app.entity.TemperatureLog;

import java.time.LocalDateTime;

public record TemperatureLogResponse(
        Long id,
        Long machineId,
        Double temperature,
        Double humidity,
        DoorStatus doorStatus,
        ConnectionStatus connectionStatus,
        SensorStatus sensorStatus,
        String sensorError,
        LocalDateTime recordedAt,
        boolean doorOpen,
        Long simulatedAtEpochMs,
        Long publishedAtEpochMs
) {
    public TemperatureLogResponse(Long id, Long machineId, Double temperature, Double humidity,
                                  LocalDateTime recordedAt) {
        this(id, machineId, temperature, humidity, DoorStatus.CLOSED, ConnectionStatus.ONLINE,
                SensorStatus.OK, null, recordedAt, false, null, null);
    }

    public TemperatureLogResponse(Long id, Long machineId, Double temperature, Double humidity,
                                  DoorStatus doorStatus, ConnectionStatus connectionStatus,
                                  SensorStatus sensorStatus, String sensorError, LocalDateTime recordedAt,
                                  boolean doorOpen) {
        this(id, machineId, temperature, humidity, doorStatus, connectionStatus, sensorStatus,
                sensorError, recordedAt, doorOpen, null, null);
    }

    public static TemperatureLogResponse from(TemperatureLog log) {
        return from(log, null, null);
    }

    public static TemperatureLogResponse from(
            TemperatureLog log, Long simulatedAtEpochMs, Long publishedAtEpochMs) {
        DoorStatus doorStatus = log.getDoorStatus() == null ? DoorStatus.CLOSED : log.getDoorStatus();
        return new TemperatureLogResponse(
                log.getId(),
                log.getMachine().getId(),
                log.getTemperature(),
                log.getHumidity(),
                doorStatus,
                log.getConnectionStatus() == null ? ConnectionStatus.ONLINE : log.getConnectionStatus(),
                log.getSensorStatus() == null ? SensorStatus.OK : log.getSensorStatus(),
                log.getSensorError(),
                log.getRecordedAt(),
                doorStatus == DoorStatus.OPEN,
                simulatedAtEpochMs,
                publishedAtEpochMs
        );
    }
}
