package com.example.app.service.impl;

import com.example.app.client.AuditLogClient;
import com.example.app.dto.event.AuditLogEvent;
import com.example.app.dto.request.LocationRequest;
import com.example.app.dto.response.LocationResponse;
import com.example.app.entity.Location;
import com.example.app.repository.LocationRepository;
import com.example.app.service.AuditLogSupport;
import com.example.app.service.LocationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class LocationServiceImpl implements LocationService {

    private final LocationRepository locationRepository;
    private final AuditLogClient auditLogClient;

    @Override
    @Transactional(readOnly = true)
    public List<LocationResponse> getAll() {
        return locationRepository.findAll().stream().map(LocationResponse::from).toList();
    }

    @Override
    @Transactional
    public LocationResponse create(LocationRequest request) {
        Location location = new Location(
                request.name(),
                request.address(),
                request.city(),
                request.latitude(),
                request.longitude()
        );
        Location saved = locationRepository.save(location);
        try {
            AuditLogEvent event = AuditLogSupport.event("CREATE",
                    "Tạo địa điểm đặt máy mới #" + saved.getId() + " (" + saved.getName() + " - " + saved.getCity() + ")",
                    null);
            auditLogClient.recordAuditLog(event);
        } catch (RuntimeException exception) {
            log.warn("Không ghi được audit tạo địa điểm #{} qua identity-service; nghiệp vụ chính vẫn tiếp tục.",
                    saved.getId(), exception);
        }
        return LocationResponse.from(saved);
    }
}