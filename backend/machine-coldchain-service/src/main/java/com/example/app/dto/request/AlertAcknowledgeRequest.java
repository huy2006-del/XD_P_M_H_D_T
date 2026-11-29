package com.example.app.dto.request;

import jakarta.validation.constraints.Size;

public record AlertAcknowledgeRequest(
        @Size(max = 150) String acknowledgedBy,
        @Size(max = 2000) String note
) {
}
