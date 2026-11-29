package com.example.app.service.impl;

import com.example.app.dto.request.SimulatorModeRequest;
import com.example.app.dto.response.TemperatureLogResponse;
import com.example.app.entity.ConnectionStatus;
import com.example.app.entity.DoorStatus;
import com.example.app.entity.MachineStatus;
import com.example.app.entity.SensorStatus;
import com.example.app.entity.SimulationMode;
import com.example.app.entity.TemperatureLog;
import com.example.app.entity.VendingMachine;
import com.example.app.exception.BusinessRuleException;
import com.example.app.exception.ResourceNotFoundException;
import com.example.app.repository.TemperatureLogRepository;
import com.example.app.repository.VendingMachineRepository;
import com.example.app.service.AlertService;
import com.example.app.service.TelemetryService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ThreadLocalRandom;

@Service
@RequiredArgsConstructor
public class TelemetryServiceImpl implements TelemetryService {

    private static final double MIN_TEMPERATURE = 3.5;
    private static final double TEMPERATURE_RANGE = 3.0;
    private static final double MIN_HUMIDITY = 80.0;
    private static final double HUMIDITY_RANGE = 10.0;

    private final VendingMachineRepository vendingMachineRepository;
    private final TemperatureLogRepository temperatureLogRepository;
    private final AlertService alertService;
    private final SimpMessagingTemplate messagingTemplate;
    private final ConcurrentMap<Long, SimulatorModeRequest> simulationModes = new ConcurrentHashMap<>();

    @Override
    @Transactional(readOnly = true)
    public TemperatureLogResponse getLatest(Long machineId) {
        if (!vendingMachineRepository.existsById(machineId)) {
            throw new ResourceNotFoundException("Không tìm thấy máy bán hàng có id: " + machineId);
        }
        TemperatureLog log = temperatureLogRepository.findTopByMachineIdOrderByRecordedAtDescIdDesc(machineId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Máy bán hàng chưa có dữ liệu nhiệt độ: " + machineId
                ));
        return TemperatureLogResponse.from(log);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TemperatureLogResponse> getHistory(Long machineId, int limit) {
        if (!vendingMachineRepository.existsById(machineId)) {
            throw new ResourceNotFoundException("Không tìm thấy máy bán hàng có id: " + machineId);
        }
        return temperatureLogRepository.findByMachineIdOrderByRecordedAtDescIdDesc(
                        machineId, PageRequest.of(0, limit))
                .stream()
                .map(TemperatureLogResponse::from)
                .toList();
    }

    @Override
    @Transactional
    public TemperatureLogResponse recordTemperature(Long machineId, double temperature, double humidity) {
        VendingMachine machine = findMachine(machineId);
        return persistAndPublish(machine, temperature, humidity, DoorStatus.CLOSED,
                connectionStatus(machine), SensorStatus.OK, null, true);
    }

    @Override
    @Transactional
    public void captureOnlineMachines() {
        List<VendingMachine> onlineMachines = vendingMachineRepository.findByStatus(MachineStatus.ONLINE);
        for (VendingMachine machine : onlineMachines) {
            SimulatorModeRequest configuration = simulationModes.getOrDefault(machine.getId(),
                    new SimulatorModeRequest(SimulationMode.NORMAL, null, null, false));
            SimulationMode mode = configuration.mode();
            if (mode == SimulationMode.OFFLINE) {
                machine.changeStatus(MachineStatus.OFFLINE);
                vendingMachineRepository.save(machine);
                emitOfflineState(machine);
                continue;
            }
            captureForMode(machine, configuration);
        }
    }

    @Override
    @Transactional
    public void togglePower(Long machineId) {
        VendingMachine machine = findMachine(machineId);
        if (machine.getStatus() != MachineStatus.ONLINE && machine.getStatus() != MachineStatus.OFFLINE) {
            throw new BusinessRuleException("Chỉ có thể bật/tắt máy đang ONLINE hoặc OFFLINE.");
        }
        machine.togglePower();
        vendingMachineRepository.save(machine);
        simulationModes.put(machineId, new SimulatorModeRequest(
                machine.getStatus() == MachineStatus.OFFLINE ? SimulationMode.OFFLINE : SimulationMode.NORMAL,
                null, null, false));
    }

    @Override
    @Transactional
    public TemperatureLogResponse setSimulationMode(Long machineId, SimulatorModeRequest request) {
        VendingMachine machine = findMachine(machineId);
        simulationModes.put(machineId, request);

        if (request.mode() == SimulationMode.OFFLINE) {
            machine.changeStatus(MachineStatus.OFFLINE);
            vendingMachineRepository.save(machine);
            return request.triggerNow() ? emitOfflineState(machine) : null;
        }

        if (machine.getStatus() == MachineStatus.OFFLINE) {
            machine.changeStatus(MachineStatus.ONLINE);
            vendingMachineRepository.save(machine);
        }
        return request.triggerNow()
                ? captureForMode(machine, request)
                : null;
    }

    private TemperatureLogResponse captureForMode(VendingMachine machine, SimulatorModeRequest configuration) {
        SimulationMode mode = configuration.mode();
        Double requestedTemperature = configuration.temperature();
        Double requestedHumidity = configuration.humidity();
        TemperatureLog previousLog = temperatureLogRepository
                .findTopByMachineIdOrderByRecordedAtDescIdDesc(machine.getId()).orElse(null);
        double temperature;
        double humidity = mode == SimulationMode.NORMAL || requestedHumidity == null
                ? MIN_HUMIDITY + ThreadLocalRandom.current().nextDouble(HUMIDITY_RANGE) : requestedHumidity;
        DoorStatus doorStatus = DoorStatus.CLOSED;
        SensorStatus sensorStatus = SensorStatus.OK;
        String sensorError = null;

        switch (mode) {
            case NORMAL -> temperature = MIN_TEMPERATURE + ThreadLocalRandom.current().nextDouble(TEMPERATURE_RANGE);
            case TEMP_HIGH -> temperature = requestedTemperature == null
                    ? 11.0 + ThreadLocalRandom.current().nextDouble(3.0)
                    : requestedTemperature;
            case DOOR_OPEN -> {
                doorStatus = DoorStatus.OPEN;
                double previousTemperature = previousLog == null || previousLog.getTemperature() == null
                        || previousLog.getTemperature() < -40.0
                        ? 8.6 : previousLog.getTemperature();
                temperature = requestedTemperature == null
                        ? Math.max(9.0, previousTemperature + 0.4) : requestedTemperature;
                if (requestedHumidity == null && previousLog != null && previousLog.getHumidity() != null) {
                    humidity = previousLog.getHumidity();
                }
            }
            case SENSOR_ERROR -> {
                temperature = -999.0;
                sensorStatus = SensorStatus.ERROR;
                sensorError = "Mất tín hiệu đầu dò nhiệt độ/độ ẩm (mô phỏng)";
            }
            case OFFLINE -> {
                machine.changeStatus(MachineStatus.OFFLINE);
                vendingMachineRepository.save(machine);
                return emitOfflineState(machine);
            }
            default -> throw new IllegalStateException("Unsupported simulator mode: " + mode);
        }
        return persistAndPublish(machine, temperature, humidity, doorStatus, ConnectionStatus.ONLINE,
                sensorStatus, sensorError, true);
    }

    private TemperatureLogResponse emitOfflineState(VendingMachine machine) {
        TemperatureLog previousLog = temperatureLogRepository
                .findTopByMachineIdOrderByRecordedAtDescIdDesc(machine.getId()).orElse(null);
        double temperature = previousLog == null || previousLog.getTemperature() == null
                ? 5.0 : previousLog.getTemperature();
        double humidity = previousLog == null || previousLog.getHumidity() == null
                ? 85.0 : previousLog.getHumidity();
        return persistAndPublish(machine, temperature, humidity, DoorStatus.CLOSED,
                ConnectionStatus.OFFLINE, SensorStatus.OK, null, false);
    }

    private TemperatureLogResponse persistAndPublish(VendingMachine machine, double temperature, double humidity,
                                                     DoorStatus doorStatus, ConnectionStatus connectionStatus,
                                                     SensorStatus sensorStatus, String sensorError,
                                                     boolean updateHeartbeat) {
        LocalDateTime recordedAt = LocalDateTime.now();
        if (updateHeartbeat && machine.getStatus() == MachineStatus.ONLINE
                && connectionStatus == ConnectionStatus.ONLINE) {
            machine.updateLastPingAt(recordedAt);
            vendingMachineRepository.save(machine);
        }
        TemperatureLog log = temperatureLogRepository.save(new TemperatureLog(machine, temperature, humidity,
                doorStatus, connectionStatus, sensorStatus, sensorError, recordedAt));
        if (sensorStatus == SensorStatus.OK && connectionStatus == ConnectionStatus.ONLINE) {
            alertService.evaluateTemperature(machine, temperature, temperature > 12.0);
        }
        TemperatureLogResponse response = TemperatureLogResponse.from(log);
        messagingTemplate.convertAndSend("/topic/telemetry/" + machine.getId(), response);
        return response;
    }

    private ConnectionStatus connectionStatus(VendingMachine machine) {
        return machine.getStatus() == MachineStatus.ONLINE ? ConnectionStatus.ONLINE : ConnectionStatus.OFFLINE;
    }

    private VendingMachine findMachine(Long machineId) {
        return vendingMachineRepository.findById(machineId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy máy bán hàng có id: " + machineId
                ));
    }
}
