package com.example.app.client;

import com.example.app.dto.MachineSlotInventoryRequest;
import com.example.app.dto.MachineSlotInventoryResponse;
import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import java.util.List;

@FeignClient(name = "machine-coldchain-service", configuration = MachineSlotClient.InternalGatewayConfig.class)
public interface MachineSlotClient {

    class InternalGatewayConfig {
        @Bean
        RequestInterceptor gatewaySecretInterceptor(
                @Value("${internal.gateway.secret:FV_INTERNAL_GATEWAY_SECRET_2026}") String secret) {
            return template -> template.header("X-Gateway-Secret", secret);
        }
    }

    record MachineLocation(Long id, Location location) {
        public record Location(Long id, String name) {}
    }

    @GetMapping("/api/v1/machines")
    List<MachineLocation> getMachineLocations();

    @GetMapping("/api/v1/machines/{machineId}")
    void requireMachine(@PathVariable("machineId") Long machineId);

    @GetMapping("/api/v1/machines/{machineId}/slots")
    List<MachineSlotInventoryResponse> getMachineSlots(@PathVariable("machineId") Long machineId);

    @GetMapping("/internal/api/v1/slots/{slotId}")
    MachineSlotInventoryResponse getSlot(@PathVariable("slotId") Long slotId);

    @PatchMapping("/internal/api/v1/slots/{slotId}/stock")
    void updateStock(
            @PathVariable("slotId") Long slotId,
            @RequestBody MachineSlotInventoryRequest request
    );
}
