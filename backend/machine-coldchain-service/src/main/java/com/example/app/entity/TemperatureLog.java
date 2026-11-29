package com.example.app.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "temperature_logs")
@Getter
@NoArgsConstructor
public class TemperatureLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "machine_id", nullable = false)
    private VendingMachine machine;

    @Column(nullable = false)
    private Double temperature;

    @Column(nullable = false)
    private Double humidity;

    @Enumerated(EnumType.STRING)
    @Column(name = "door_status", length = 20, nullable = true)
    private DoorStatus doorStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "connection_status", length = 20, nullable = true)
    private ConnectionStatus connectionStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "sensor_status", length = 20, nullable = true)
    private SensorStatus sensorStatus;

    @Column(name = "sensor_error", length = 500, nullable = true)
    private String sensorError;

    @Column(name = "recorded_at", nullable = false)
    private LocalDateTime recordedAt;

    public TemperatureLog(VendingMachine machine, Double temperature, Double humidity, LocalDateTime recordedAt) {
        this(machine, temperature, humidity, DoorStatus.CLOSED, ConnectionStatus.ONLINE,
                SensorStatus.OK, null, recordedAt);
    }

    public TemperatureLog(VendingMachine machine, Double temperature, Double humidity,
                          DoorStatus doorStatus, ConnectionStatus connectionStatus,
                          SensorStatus sensorStatus, String sensorError, LocalDateTime recordedAt) {
        this.machine = machine;
        this.temperature = temperature;
        this.humidity = humidity;
        this.doorStatus = doorStatus;
        this.connectionStatus = connectionStatus;
        this.sensorStatus = sensorStatus;
        this.sensorError = sensorError;
        this.recordedAt = recordedAt;
    }
}
