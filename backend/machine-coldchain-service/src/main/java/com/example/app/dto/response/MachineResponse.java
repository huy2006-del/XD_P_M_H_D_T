package com.example.app.dto.response;

import com.example.app.entity.ConnectionStatus;
import com.example.app.entity.DoorStatus;
import com.example.app.entity.MachineStatus;
import com.example.app.entity.SensorStatus;
import com.example.app.entity.TemperatureLog;
import com.example.app.entity.VendingMachine;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record MachineResponse(
        Long id,
        String serialNumber,
        String name,
        String model,
        String status,
        LocationSummary location,
        String locationName,
        OperatorResponse operator,
        LocalDateTime lastPingAt,
        BigDecimal tempMinThreshold,
        BigDecimal tempMaxThreshold,
        Double currentTemp,
        Double currentHumidity,
        DoorStatus doorStatus,
        ConnectionStatus connectionStatus,
        SensorStatus sensorStatus
) {
    public static MachineResponse from(VendingMachine machine, Double currentTemp) {
        return from(machine, currentTemp, null, null, null, null);
    }

    public static MachineResponse from(VendingMachine machine, TemperatureLog latestLog) {
        return from(machine,
                latestLog == null ? null : latestLog.getTemperature(),
                latestLog == null ? null : latestLog.getHumidity(),
                latestLog == null ? null : latestLog.getDoorStatus(),
                latestLog == null ? null : latestLog.getConnectionStatus(),
                latestLog == null ? null : latestLog.getSensorStatus());
    }

    private static MachineResponse from(VendingMachine machine, Double currentTemp, Double currentHumidity,
                                        DoorStatus doorStatus, ConnectionStatus connectionStatus,
                                        SensorStatus sensorStatus) {
        ConnectionStatus machineConnection = machine.getStatus() == MachineStatus.ONLINE
                ? ConnectionStatus.ONLINE : ConnectionStatus.OFFLINE;
        return new MachineResponse(
                machine.getId(),
                machine.getSerialNumber(),
                machine.getName(),
                machine.getModel(),
                machine.getStatus().name(),
                new LocationSummary(
                        machine.getLocation().getId(),
                        machine.getLocation().getName(),
                        machine.getLocation().getAddress()
                ),
                machine.getLocation().getName(),
                OperatorResponse.from(machine.getOperatorId()),
                machine.getLastPingAt(),
                machine.getTempMinThreshold(),
                machine.getTempMaxThreshold(),
                currentTemp,
                currentHumidity,
                doorStatus == null ? DoorStatus.CLOSED : doorStatus,
                connectionStatus == null ? machineConnection : connectionStatus,
                sensorStatus == null ? SensorStatus.OK : sensorStatus
        );
    }

    public record LocationSummary(Long id, String name, String address) {
    }
}
