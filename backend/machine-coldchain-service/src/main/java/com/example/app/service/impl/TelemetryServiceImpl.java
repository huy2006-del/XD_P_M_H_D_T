package com.example.app.service.impl;

import com.example.app.dto.request.SimulatorModeRequest;
import com.example.app.dto.response.TemperatureLogResponse;
import com.example.app.entity.ConnectionStatus;
import com.example.app.entity.AlertStatus;
import com.example.app.entity.DoorStatus;
import com.example.app.entity.MachineStatus;
import com.example.app.entity.SensorStatus;
import com.example.app.entity.SimulationMode;
import com.example.app.entity.TemperatureLog;
import com.example.app.entity.VendingMachine;
import com.example.app.exception.BusinessRuleException;
import com.example.app.exception.ResourceNotFoundException;
import com.example.app.repository.TemperatureLogRepository;
import com.example.app.repository.AlertRepository;
import com.example.app.repository.VendingMachineRepository;
import com.example.app.service.AlertService;
import com.example.app.service.MachineStatusPublisher;
import com.example.app.service.TelemetryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
@Slf4j
public class TelemetryServiceImpl implements TelemetryService {

    private static final double MIN_TEMPERATURE = 3.5;
    private static final double TEMPERATURE_RANGE = 3.0;
    private static final double MIN_HUMIDITY = 80.0;
    private static final double HUMIDITY_RANGE = 10.0;

    private final VendingMachineRepository vendingMachineRepository;
    private final TemperatureLogRepository temperatureLogRepository;
    private final AlertService alertService;
    private final SimpMessagingTemplate messagingTemplate;
    private final AlertRepository alertRepository;
    private final MachineStatusPublisher machineStatusPublisher;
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
        long simulatedAtEpochMs = System.currentTimeMillis();
        VendingMachine machine = findMachine(machineId);
        return persistAndPublish(machine, temperature, humidity, DoorStatus.CLOSED,
                connectionStatus(machine), SensorStatus.OK, null, true, simulatedAtEpochMs);
    }

    @Override
    @Transactional
    public void captureOnlineMachines() {
        List<VendingMachine> onlineMachines = vendingMachineRepository.findByStatus(MachineStatus.ONLINE);
        for (VendingMachine machine : onlineMachines) {
            long simulatedAtEpochMs = System.currentTimeMillis();
            if (machine.getLastPingAt() != null
                    && java.time.Duration.between(machine.getLastPingAt(), LocalDateTime.now()).getSeconds() > 30) {
                alertService.evaluateOffline(machine, simulatedAtEpochMs);
                continue;
            }
            SimulatorModeRequest configuration = simulationModes.getOrDefault(machine.getId(),
                    new SimulatorModeRequest(SimulationMode.NORMAL, null, null, false));
            SimulationMode mode = configuration.mode();
            if (mode == SimulationMode.OFFLINE) {
                machine.changeStatus(MachineStatus.OFFLINE);
                vendingMachineRepository.save(machine);
                emitOfflineState(machine, simulatedAtEpochMs);
                continue;
            }
            captureForMode(machine, configuration, simulatedAtEpochMs);
        }
    }

    @Override
    @Transactional
    public void togglePower(Long machineId) {
        long simulatedAtEpochMs = System.currentTimeMillis();
        VendingMachine machine = findMachine(machineId);
        if (machine.getStatus() != MachineStatus.ONLINE && machine.getStatus() != MachineStatus.OFFLINE) {
            throw new BusinessRuleException("Chỉ có thể bật/tắt máy đang ONLINE hoặc OFFLINE.");
        }
        MachineStatus previousStatus = machine.getStatus();
        if (previousStatus == MachineStatus.OFFLINE) {
            SimulatorModeRequest currentMode = simulationModes.get(machineId);
            if (currentMode != null && currentMode.mode() == SimulationMode.OFFLINE) {
                simulationModes.put(machineId, new SimulatorModeRequest(SimulationMode.NORMAL, null, null, false));
            }
            assertRecoveryReady(machine);
        }
        machine.togglePower();
        VendingMachine saved = vendingMachineRepository.save(machine);
        SimulationMode nextMode = machine.getStatus() == MachineStatus.OFFLINE
                ? SimulationMode.OFFLINE : SimulationMode.NORMAL;
        simulationModes.put(machineId, new SimulatorModeRequest(nextMode, null, null, false));
        machineStatusPublisher.publish(saved, simulatedAtEpochMs);
        if (nextMode == SimulationMode.NORMAL) {
            captureForMode(saved, new SimulatorModeRequest(SimulationMode.NORMAL, null, null, true), simulatedAtEpochMs);
        }
    }

    @Override
    @Transactional
    public TemperatureLogResponse setSimulationMode(Long machineId, SimulatorModeRequest request) {
        long simulatedAtEpochMs = System.currentTimeMillis();
        VendingMachine machine = findMachine(machineId);
        simulationModes.put(machineId, request);

        if (request.mode() == SimulationMode.OFFLINE) {
            boolean changed = machine.getStatus() != MachineStatus.OFFLINE;
            machine.changeStatus(MachineStatus.OFFLINE);
            VendingMachine saved = vendingMachineRepository.save(machine);
            if (changed) {
                machineStatusPublisher.publish(saved, simulatedAtEpochMs);
            }
            return request.triggerNow() ? emitOfflineState(machine, simulatedAtEpochMs) : null;
        }

        return request.triggerNow()
                ? captureForMode(machine, request, simulatedAtEpochMs)
                : null;
    }

    @Override
    @Transactional(readOnly = true)
    public void assertRecoveryReady(VendingMachine machine) {
        if (alertRepository.existsByMachineIdAndStatusNot(machine.getId(), AlertStatus.RESOLVED)) {
            throw new BusinessRuleException(
                    "Không thể mở lại máy khi vẫn còn cảnh báo chưa xử lý; hãy giải quyết tất cả cảnh báo trước.");
        }
        SimulatorModeRequest currentMode = simulationModes.getOrDefault(machine.getId(),
                new SimulatorModeRequest(SimulationMode.NORMAL, null, null, false));
        if (currentMode.mode() != SimulationMode.NORMAL) {
            throw new BusinessRuleException(
                    "Trạng thái cảm biến/nhiệt độ hiện tại chưa ổn định để mở lại máy; hãy đặt VirtualIoTSimulator về NORMAL.");
        }
        TemperatureLog latest = temperatureLogRepository
                .findTopByMachineIdOrderByRecordedAtDescIdDesc(machine.getId())
                .orElseThrow(() -> new BusinessRuleException(
                        "Không thể mở lại máy khi chưa có telemetry mới để xác nhận trạng thái ổn định."));
        if (latest.getSensorStatus() == SensorStatus.ERROR
                || (latest.getConnectionStatus() == ConnectionStatus.OFFLINE
                    && machine.getStatus() != MachineStatus.OFFLINE
                    && machine.getStatus() != MachineStatus.OUT_OF_ORDER
                    && machine.getStatus() != MachineStatus.MAINTENANCE)
                || latest.getDoorStatus() == DoorStatus.OPEN
                || latest.getTemperature() == null
                || !Double.isFinite(latest.getTemperature())
                || latest.getTemperature() < machine.getTempMinThreshold().doubleValue()
                || latest.getTemperature() > machine.getTempMaxThreshold().doubleValue()
                || latest.getHumidity() == null
                || !Double.isFinite(latest.getHumidity())
                || latest.getHumidity() < 0.0 || latest.getHumidity() > 100.0) {
            throw new BusinessRuleException(
                    "Trạng thái cảm biến/nhiệt độ hiện tại chưa ổn định để mở lại máy; cần telemetry hợp lệ trong ngưỡng.");
        }
    }

    private TemperatureLogResponse captureForMode(
            VendingMachine machine, SimulatorModeRequest configuration, Long simulatedAtEpochMs) {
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
                return emitOfflineState(machine, simulatedAtEpochMs);
            }
            default -> throw new IllegalStateException("Unsupported simulator mode: " + mode);
        }
        return persistAndPublish(machine, temperature, humidity, doorStatus, ConnectionStatus.ONLINE,
                sensorStatus, sensorError, true, simulatedAtEpochMs);
    }

    private TemperatureLogResponse emitOfflineState(VendingMachine machine, Long simulatedAtEpochMs) {
        TemperatureLog previousLog = temperatureLogRepository
                .findTopByMachineIdOrderByRecordedAtDescIdDesc(machine.getId()).orElse(null);
        double temperature = previousLog == null || previousLog.getTemperature() == null
                ? 5.0 : previousLog.getTemperature();
        double humidity = previousLog == null || previousLog.getHumidity() == null
                ? 85.0 : previousLog.getHumidity();
        return persistAndPublish(machine, temperature, humidity, DoorStatus.CLOSED,
                ConnectionStatus.OFFLINE, SensorStatus.OK, null, false, simulatedAtEpochMs);
    }

    private TemperatureLogResponse persistAndPublish(VendingMachine machine, double temperature, double humidity,
                                                     DoorStatus doorStatus, ConnectionStatus connectionStatus,
                                                     SensorStatus sensorStatus, String sensorError,
                                                     boolean updateHeartbeat, Long simulatedAtEpochMs) {
        LocalDateTime recordedAt = LocalDateTime.now();
        if (updateHeartbeat && machine.getStatus() == MachineStatus.ONLINE
                && connectionStatus == ConnectionStatus.ONLINE) {
            machine.updateLastPingAt(recordedAt);
            vendingMachineRepository.save(machine);
        }
        TemperatureLog log = temperatureLogRepository.save(new TemperatureLog(machine, temperature, humidity,
                doorStatus, connectionStatus, sensorStatus, sensorError, recordedAt));
        alertService.evaluateTelemetry(machine, log, temperature > 12.0, simulatedAtEpochMs);
        long publishedAtEpochMs = System.currentTimeMillis();
        TemperatureLogResponse response =
                TemperatureLogResponse.from(log, simulatedAtEpochMs, publishedAtEpochMs);
        String topic = "/topic/machines/" + machine.getId() + "/telemetry";
        messagingTemplate.convertAndSend(topic, response);
        logLatency(machine.getId(), "TELEMETRY", simulatedAtEpochMs, publishedAtEpochMs);
        messagingTemplate.convertAndSend("/topic/telemetry/" + machine.getId(), response);
        return response;
    }

    private void logLatency(Long machineId, String eventType, Long simulatedAtEpochMs, long publishedAtEpochMs) {
        Long simulatorToPublishMs = simulatedAtEpochMs == null
                ? null : publishedAtEpochMs - simulatedAtEpochMs;
        log.info("[LATENCY BE] machineId={}, eventType={}, simulatorToPublishMs={}ms, simulatedAt={}, publishedAt={}",
                machineId, eventType, simulatorToPublishMs, simulatedAtEpochMs, publishedAtEpochMs);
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
