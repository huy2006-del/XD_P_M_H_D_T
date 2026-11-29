package com.example.app.service;

import com.example.app.dto.response.MachineResponse;
import com.example.app.entity.TemperatureLog;
import com.example.app.entity.VendingMachine;
import com.example.app.repository.TemperatureLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MachineStatusPublisher {

    private final TemperatureLogRepository temperatureLogRepository;
    private final SimpMessagingTemplate messagingTemplate;

    public void publish(VendingMachine machine) {
        TemperatureLog latestLog = temperatureLogRepository
                .findTopByMachineIdOrderByRecordedAtDescIdDesc(machine.getId())
                .orElse(null);
        MachineResponse response = MachineResponse.from(machine, latestLog);
        messagingTemplate.convertAndSend("/topic/machines/" + machine.getId() + "/status", response);
        messagingTemplate.convertAndSend("/topic/kiosk/" + machine.getId(), response);
    }
}
