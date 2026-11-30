package com.example.app.dto.response;

public record OperatorResponse(String id, String fullName) {
    public static OperatorResponse from(String operatorId) {
        return operatorId == null ? null : new OperatorResponse(operatorId, null);
    }
}
