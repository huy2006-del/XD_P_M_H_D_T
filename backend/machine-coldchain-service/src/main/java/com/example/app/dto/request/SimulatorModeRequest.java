package com.example.app.dto.request;

import com.example.app.entity.SimulationMode;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

public record SimulatorModeRequest(
        @NotNull SimulationMode mode,
        @DecimalMin("-40.0") @DecimalMax("80.0") Double temperature,
        @DecimalMin("0.0") @DecimalMax("100.0") Double humidity,
        Boolean triggerNow
) {
    public SimulatorModeRequest {
        if (triggerNow == null) {
            triggerNow = true;
        }
    }
}
