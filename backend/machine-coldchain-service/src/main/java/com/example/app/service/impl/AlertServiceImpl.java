package com.example.app.service.impl;

import com.example.app.client.AuditLogClient;
import com.example.app.dto.event.AuditLogEvent;
import com.example.app.dto.response.AlertResponse;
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
import com.example.app.exception.BusinessRuleException;
import com.example.app.exception.ResourceNotFoundException;
import com.example.app.repository.AlertRepository;
import com.example.app.repository.VendingMachineRepository;
import com.example.app.service.AlertService;
import com.example.app.service.AuditLogSupport;
import com.example.app.service.MachineStatusPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Service
@RequiredArgsConstructor
@Slf4j
public class AlertServiceImpl implements AlertService {

    private static final int CRITICAL_VIOLATION_COUNT = 3;
    private static final double EMERGENCY_TEMPERATURE = 12.0;

    private final AlertRepository alertRepository;
    private final VendingMachineRepository vendingMachineRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final AuditLogClient auditLogClient;
    private final MachineStatusPublisher machineStatusPublisher;

    private final ConcurrentMap<String, Integer> consecutiveViolations = new ConcurrentHashMap<>();
    private final ConcurrentMap<Long, Integer> consecutiveDoorOpen = new ConcurrentHashMap<>();

    @Override
    @Transactional(readOnly = true)
    public List<AlertResponse> getAlerts(AlertStatus status, AlertSeverity severity, Long machineId) {
        Specification<Alert> specification = (root, query, builder) -> builder.conjunction();
        if (status != null) {
            specification = specification.and((root, query, builder) -> builder.equal(root.get("status"), status));
        }
        if (severity != null) {
            specification = specification.and((root, query, builder) -> builder.equal(root.get("severity"), severity));
        }
        if (machineId != null) {
            specification = specification.and((root, query, builder) -> builder.equal(root.get("machineId"), machineId));
        }
        Sort newestFirst = Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id"));
        return alertRepository.findAll(specification, newestFirst).stream().map(AlertResponse::from).toList();
    }

    @Override
    @Transactional
    public AlertResponse acknowledge(Long alertId) {
        return acknowledge(alertId, null, null);
    }

    @Override
    @Transactional
    public AlertResponse acknowledge(Long alertId, String acknowledgedBy, String note) {
        Alert alert = findAlert(alertId);
        String cleanNote = note == null || note.isBlank() ? null : note.trim();
        try {
            alert.acknowledge(acknowledgedBy, cleanNote, LocalDateTime.now());
        } catch (IllegalStateException exception) {
            throw new BusinessRuleException(exception.getMessage());
        }
        AlertResponse response = AlertResponse.from(alertRepository.save(alert));
        publishAlert(response, null);
        recordAudit("ALERT_ACKNOWLEDGED", "Tiếp nhận cảnh báo #" + alertId
                + (cleanNote == null ? "" : ": " + cleanNote), acknowledgedBy);
        return response;
    }

    @Override
    @Transactional
    public AlertResponse resolve(Long alertId, String resolvedBy, String resolutionNote) {
        Alert alert = findAlert(alertId);
        try {
            alert.resolve(resolvedBy, resolutionNote.trim(), LocalDateTime.now());
        } catch (IllegalStateException exception) {
            throw new BusinessRuleException(exception.getMessage());
        }
        AlertResponse response = AlertResponse.from(alertRepository.save(alert));
        publishAlert(response, null);
        recordAudit("ALERT_RESOLVED", "Giải quyết cảnh báo #" + alertId + ": " + resolutionNote.trim(),
                resolvedBy);
        return response;
    }

    @Override
    @Transactional
    public Optional<AlertResponse> evaluateTemperature(VendingMachine machine, double temperature,
                                                       boolean forceCritical) {
        return evaluateTemperatureCondition(machine, temperature, forceCritical, null);
    }

    @Override
    @Transactional
    public List<AlertResponse> evaluateTelemetry(VendingMachine machine, TemperatureLog log,
                                                 boolean forceCritical) {
        return evaluateTelemetry(machine, log, forceCritical, null);
    }

    @Override
    @Transactional
    public List<AlertResponse> evaluateTelemetry(VendingMachine machine, TemperatureLog log,
                                                 boolean forceCritical, Long simulatedAtEpochMs) {
        List<AlertResponse> published = new ArrayList<>();
        Long machineId = machine.getId();
        double temperature = log.getTemperature();
        double humidity = log.getHumidity();
        boolean invalidMeasurement = log.getSensorStatus() == SensorStatus.ERROR
                || !Double.isFinite(temperature) || temperature < -40.0 || temperature > 80.0
                || !Double.isFinite(humidity) || humidity < 0.0 || humidity > 100.0;

        if (invalidMeasurement) {
            resetTemperatureCounters(machineId);
            publishIfNewOrEscalated(published, machine, AlertType.SENSOR_ERROR, AlertSeverity.CRITICAL,
                    "Máy " + machine.getSerialNumber() + " báo lỗi cảm biến hoặc giá trị telemetry không hợp lệ.",
                    simulatedAtEpochMs);
        } else {
            evaluateTemperatureCondition(machine, temperature, forceCritical, simulatedAtEpochMs)
                    .ifPresent(published::add);
        }

        if (log.getDoorStatus() == DoorStatus.OPEN) {
            int count = consecutiveDoorOpen.merge(machineId, 1, Integer::sum);
            AlertSeverity severity = count >= CRITICAL_VIOLATION_COUNT
                    ? AlertSeverity.CRITICAL : AlertSeverity.WARNING;
            publishIfNewOrEscalated(published, machine, AlertType.DOOR_AJAR, severity,
                    "Cửa máy " + machine.getSerialNumber() + " đang mở (liên tục " + count + " chu kỳ).",
                    simulatedAtEpochMs);
        } else {
            consecutiveDoorOpen.remove(machineId);
        }

        if (log.getConnectionStatus() == ConnectionStatus.OFFLINE) {
            publishIfNewOrEscalated(published, machine, AlertType.OFFLINE, AlertSeverity.CRITICAL,
                    "Máy " + machine.getSerialNumber() + " mất kết nối trong mô phỏng.",
                    simulatedAtEpochMs);
        }
        return published;
    }

    @Override
    @Transactional
    public Optional<AlertResponse> evaluateOffline(VendingMachine machine) {
        return evaluateOffline(machine, null);
    }

    @Override
    @Transactional
    public Optional<AlertResponse> evaluateOffline(VendingMachine machine, Long simulatedAtEpochMs) {
        if (machine.getStatus() == MachineStatus.ONLINE) {
            machine.changeStatus(MachineStatus.OFFLINE);
            VendingMachine saved = vendingMachineRepository.save(machine);
            machineStatusPublisher.publish(saved, simulatedAtEpochMs);
        }
        Optional<AlertResponse> response = upsertAlert(machine, AlertType.OFFLINE, AlertSeverity.CRITICAL,
                "Máy " + machine.getSerialNumber() + " mất heartbeat quá 30 giây.", simulatedAtEpochMs);
        return response;
    }

    private Optional<AlertResponse> evaluateTemperatureCondition(VendingMachine machine, double temperature,
                                                                 boolean forceCritical, Long simulatedAtEpochMs) {
        Long machineId = machine.getId();
        if (!Double.isFinite(temperature) || temperature < -40.0 || temperature > 80.0) {
            resetTemperatureCounters(machineId);
            return upsertAlert(machine, AlertType.SENSOR_ERROR, AlertSeverity.CRITICAL,
                    "Máy " + machine.getSerialNumber() + " báo nhiệt độ cảm biến ngoài dải hợp lệ.",
                    simulatedAtEpochMs);
        }

        boolean tooHot = temperature > machine.getTempMaxThreshold().doubleValue();
        boolean tooCold = temperature < machine.getTempMinThreshold().doubleValue();
        if (!tooHot && !tooCold) {
            resetTemperatureCounters(machineId);
            return Optional.empty();
        }

        AlertType type = tooHot ? AlertType.TEMP_HIGH : AlertType.TEMP_LOW;
        String key = machineId + ":" + type.name();
        consecutiveViolations.keySet().removeIf(counterKey -> counterKey.startsWith(machineId + ":")
                && !counterKey.equals(key));
        int count = consecutiveViolations.merge(key, 1, Integer::sum);
        boolean critical = forceCritical || temperature > EMERGENCY_TEMPERATURE
                || count >= CRITICAL_VIOLATION_COUNT;
        String message = String.format("Máy %s ghi nhận nhiệt độ %.2f°C, ngoài ngưỡng cho phép %.2f°C–%.2f°C.",
                machine.getSerialNumber(), temperature, machine.getTempMinThreshold(), machine.getTempMaxThreshold());
        return upsertAlert(machine, type, critical ? AlertSeverity.CRITICAL : AlertSeverity.WARNING,
                message, simulatedAtEpochMs);
    }

    private void publishIfNewOrEscalated(List<AlertResponse> published, VendingMachine machine, AlertType type,
                                         AlertSeverity severity, String message, Long simulatedAtEpochMs) {
        upsertAlert(machine, type, severity, message, simulatedAtEpochMs).ifPresent(published::add);
    }

    private Optional<AlertResponse> upsertAlert(VendingMachine machine, AlertType type,
                                                AlertSeverity severity, String message, Long simulatedAtEpochMs) {
        Optional<Alert> existing = alertRepository
                .findFirstByMachineIdAndAlertTypeAndStatusNotOrderByCreatedAtDesc(
                        machine.getId(), type, AlertStatus.RESOLVED);
        Alert alert;
        boolean notify;
        if (existing.isEmpty()) {
            alert = alertRepository.save(new Alert(machine.getId(), type, severity, message, LocalDateTime.now()));
            notify = true;
        } else {
            alert = existing.get();
            if (severity == AlertSeverity.CRITICAL) {
                notify = alert.escalateToCritical(message);
                if (!notify) {
                    alert.updateMessage(message);
                }
            } else {
                notify = false;
                alert.updateMessage(message);
            }
            alert = alertRepository.save(alert);
        }

        if (severity == AlertSeverity.CRITICAL) {
            lockMachine(machine, type == AlertType.OFFLINE, simulatedAtEpochMs);
        }
        if (notify) {
            AlertResponse response = AlertResponse.from(alert, simulatedAtEpochMs, null);
            publishAlert(response, simulatedAtEpochMs);
            return Optional.of(response);
        }
        return Optional.empty();
    }

    private void lockMachine(VendingMachine machine, boolean offline, Long simulatedAtEpochMs) {
        MachineStatus currentStatus = machine.getStatus();
        MachineStatus targetStatus = offline ? MachineStatus.OFFLINE : MachineStatus.OUT_OF_ORDER;
        if (currentStatus == targetStatus || currentStatus == MachineStatus.OFFLINE
                || currentStatus == MachineStatus.OUT_OF_ORDER) {
            return;
        }
        machine.changeStatus(targetStatus);
        VendingMachine saved = vendingMachineRepository.save(machine);
        machineStatusPublisher.publish(saved, simulatedAtEpochMs);
    }

    private void publishAlert(AlertResponse alert, Long simulatedAtEpochMs) {
        long publishedAtEpochMs = System.currentTimeMillis();
        AlertResponse timestamped = alert.withTimestamps(simulatedAtEpochMs, publishedAtEpochMs);
        Long simulatorToPublishMs = simulatedAtEpochMs == null
                ? null : publishedAtEpochMs - simulatedAtEpochMs;
        log.info("[LATENCY BE] machineId={}, eventType={}, simulatorToPublishMs={}ms, simulatedAt={}, publishedAt={}",
                alert.machineId(), "ALERT_" + alert.alertType(), simulatorToPublishMs,
                simulatedAtEpochMs, publishedAtEpochMs);
        messagingTemplate.convertAndSend("/topic/alerts", timestamped);
    }

    private void resetTemperatureCounters(Long machineId) {
        String prefix = machineId + ":";
        consecutiveViolations.keySet().removeIf(key -> key.startsWith(prefix));
    }

    private void recordAudit(String action, String details, String username) {
        try {
            AuditLogEvent event = AuditLogSupport.event(action, details, username);
            auditLogClient.recordAuditLog(event);
        } catch (RuntimeException exception) {
            log.warn("Không ghi được audit {} qua identity-service; nghiệp vụ chính vẫn tiếp tục.", action,
                    exception);
        }
    }

    private Alert findAlert(Long alertId) {
        return alertRepository.findById(alertId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy cảnh báo có id: " + alertId));
    }
}
