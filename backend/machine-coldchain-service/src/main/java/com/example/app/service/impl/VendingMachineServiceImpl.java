package com.example.app.service.impl;

import com.example.app.client.AuditLogClient;
import com.example.app.dto.event.AuditLogEvent;
import com.example.app.dto.request.MachineRequest;
import com.example.app.dto.response.MachineResponse;
import com.example.app.entity.Location;
import com.example.app.entity.MachineStatus;
import com.example.app.entity.VendingMachine;
import com.example.app.exception.BusinessRuleException;
import com.example.app.exception.DuplicateSerialNumberException;
import com.example.app.exception.ResourceNotFoundException;
import com.example.app.repository.LocationRepository;
import com.example.app.repository.TemperatureLogRepository;
import com.example.app.repository.VendingMachineRepository;
import com.example.app.service.AuditLogSupport;
import com.example.app.service.MachineStatusPublisher;
import com.example.app.service.TelemetryService;
import com.example.app.service.VendingMachineService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class VendingMachineServiceImpl implements VendingMachineService {

    private final VendingMachineRepository machineRepository;
    private final LocationRepository locationRepository;
    private final TemperatureLogRepository temperatureLogRepository;
    private final AuditLogClient auditLogClient;
    private final TelemetryService telemetryService;
    private final MachineStatusPublisher machineStatusPublisher;

    @Override
    @Transactional(readOnly = true)
    public List<MachineResponse> getAll(MachineStatus status, Long locationId) {
        List<VendingMachine> machines;
        if (status != null && locationId != null) {
            machines = machineRepository.findByStatusAndLocationIdOrderByIdAsc(status, locationId);
        } else if (status != null) {
            machines = machineRepository.findByStatusOrderByIdAsc(status);
        } else if (locationId != null) {
            machines = machineRepository.findByLocationIdOrderByIdAsc(locationId);
        } else {
            machines = machineRepository.findAllByOrderByIdAsc();
        }
        return machines.stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public MachineResponse getById(Long id) {
        return toResponse(findMachine(id));
    }

    @Override
    @Transactional
    public MachineResponse create(MachineRequest request) {
        if (machineRepository.existsBySerialNumber(request.serialNumber())) {
            throw new DuplicateSerialNumberException(request.serialNumber());
        }
        Location location = findLocation(request.locationId());
        validateThresholds(request.tempMinThreshold(), request.tempMaxThreshold());
        VendingMachine machine = new VendingMachine(
                request.serialNumber(),
                request.name(),
                request.model(),
                location,
                request.operatorId(),
                thresholdOrDefault(request.tempMinThreshold(), new BigDecimal("2.00")),
                thresholdOrDefault(request.tempMaxThreshold(), new BigDecimal("8.00"))
        );
        VendingMachine saved = machineRepository.save(machine);
        try {
            AuditLogEvent event = AuditLogSupport.event("CREATE",
                    "Tạo máy bán hàng mới #" + saved.getId() + " (" + saved.getSerialNumber() + " - " + saved.getName() + ")",
                    null);
            auditLogClient.recordAuditLog(event);
        } catch (RuntimeException exception) {
            log.warn("Không ghi được audit tạo máy {} qua identity-service; nghiệp vụ chính vẫn tiếp tục.",
                    saved.getSerialNumber(), exception);
        }
        return toResponse(saved);
    }

    @Override
    @Transactional
    public MachineResponse update(Long id, MachineRequest request) {
        VendingMachine machine = findMachine(id);
        if (machineRepository.existsBySerialNumberAndIdNot(request.serialNumber(), id)) {
            throw new DuplicateSerialNumberException(request.serialNumber());
        }
        BigDecimal minThreshold = thresholdOrDefault(
                request.tempMinThreshold(), machine.getTempMinThreshold()
        );
        BigDecimal maxThreshold = thresholdOrDefault(
                request.tempMaxThreshold(), machine.getTempMaxThreshold()
        );
        validateThresholds(minThreshold, maxThreshold);
        boolean thresholdsChanged = !minThreshold.equals(machine.getTempMinThreshold())
                || !maxThreshold.equals(machine.getTempMaxThreshold());
        machine.update(
                request.serialNumber(),
                request.name(),
                request.model(),
                findLocation(request.locationId()),
                request.operatorId(),
                minThreshold,
                maxThreshold
        );
        VendingMachine savedMachine = machineRepository.save(machine);
        MachineResponse response = toResponse(savedMachine);
        if (thresholdsChanged) {
            String details = "Cập nhật ngưỡng nhiệt máy " + savedMachine.getSerialNumber()
                    + ": Min=" + savedMachine.getTempMinThreshold() + "°C, Max="
                    + savedMachine.getTempMaxThreshold() + "°C";
            try {
                AuditLogEvent event = AuditLogSupport.event("THRESHOLD_UPDATED", details, null);
                auditLogClient.recordAuditLog(event);
            } catch (RuntimeException exception) {
                log.warn("Không ghi được audit THRESHOLD_UPDATED qua identity-service; nghiệp vụ chính vẫn tiếp tục.",
                        exception);
            }
        }
        return response;
    }

    @Override
    @Transactional
    public MachineResponse updateStatus(Long id, MachineStatus status) {
        VendingMachine machine = findMachine(id);
        MachineStatus previousStatus = machine.getStatus();
        if (status == MachineStatus.ONLINE && previousStatus != MachineStatus.ONLINE) {
            telemetryService.assertRecoveryReady(machine);
            machine.updateLastPingAt(LocalDateTime.now());
        }
        machine.changeStatus(status);
        VendingMachine saved = machineRepository.save(machine);
        if (previousStatus != status) {
            machineStatusPublisher.publish(saved);
            if (status == MachineStatus.ONLINE) {
                recordMachineRecovered(saved);
            }
        }
        return toResponse(saved);
    }

    private void recordMachineRecovered(VendingMachine machine) {
        try {
            AuditLogEvent event = AuditLogSupport.event("MACHINE_RECOVERED",
                    "Khôi phục máy " + machine.getSerialNumber() + " về trạng thái ONLINE.", null);
            auditLogClient.recordAuditLog(event);
        } catch (RuntimeException exception) {
            log.warn("Không ghi được audit MACHINE_RECOVERED qua identity-service; nghiệp vụ chính vẫn tiếp tục.",
                    exception);
        }
    }

    private MachineResponse toResponse(VendingMachine machine) {
        return MachineResponse.from(machine,
                temperatureLogRepository.findTopByMachineIdOrderByRecordedAtDescIdDesc(machine.getId())
                        .orElse(null));
    }

    private BigDecimal thresholdOrDefault(BigDecimal threshold, BigDecimal defaultValue) {
        return threshold == null ? defaultValue : threshold;
    }

    private void validateThresholds(BigDecimal min, BigDecimal max) {
        if (min != null && max != null && min.compareTo(max) >= 0) {
            throw new BusinessRuleException("Ngưỡng nhiệt độ tối thiểu phải nhỏ hơn ngưỡng tối đa.");
        }
    }

    private VendingMachine findMachine(Long id) {
        return machineRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy máy bán hàng có id: " + id));
    }

    private Location findLocation(Long id) {
        return locationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy địa điểm có id: " + id));
    }

}