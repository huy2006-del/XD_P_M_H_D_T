package com.example.app.service;

import com.example.app.dto.response.MachineResponse;
import com.example.app.entity.TemperatureLog;
import com.example.app.entity.VendingMachine;
import com.example.app.repository.TemperatureLogRepository;
import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class MachineStatusPublisher {

    private final TemperatureLogRepository temperatureLogRepository;
    private final SimpMessagingTemplate messagingTemplate;

    public void publish(VendingMachine machine) {
        publish(machine, null);
    }

    public void publish(VendingMachine machine, Long simulatedAtEpochMs) {
        TemperatureLog latestLog = temperatureLogRepository
                .findTopByMachineIdOrderByRecordedAtDescIdDesc(machine.getId())
                .orElse(null);
        long publishedAtEpochMs = System.currentTimeMillis();
        MachineResponse response =
                MachineResponse.from(machine, latestLog).withTimestamps(simulatedAtEpochMs, publishedAtEpochMs);
        publishTo("/topic/machines/" + machine.getId() + "/status", response, machine.getId(),
                simulatedAtEpochMs, publishedAtEpochMs);
        publishTo("/topic/kiosk/" + machine.getId(), response, machine.getId(),
                simulatedAtEpochMs, publishedAtEpochMs);
    }

    private void publishTo(String destination, MachineResponse response, Long machineId,
                           Long simulatedAtEpochMs, long publishedAtEpochMs) {
        Long simulatorToPublishMs = simulatedAtEpochMs == null
                ? null : publishedAtEpochMs - simulatedAtEpochMs;
        log.info("[LATENCY BE] machineId={}, eventType={}, simulatorToPublishMs={}ms, simulatedAt={}, publishedAt={}",
                machineId, "MACHINE_STATUS", simulatorToPublishMs, simulatedAtEpochMs, publishedAtEpochMs);
        messagingTemplate.convertAndSend(destination, response);
    }
}
