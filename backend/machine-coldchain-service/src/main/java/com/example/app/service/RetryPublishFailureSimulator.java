package com.example.app.service;

import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class RetryPublishFailureSimulator {
    private final ConcurrentHashMap<String, AtomicInteger> failuresByMachine = new ConcurrentHashMap<>();

    public void scheduleFailure(String machineId, int count) {
        failuresByMachine.compute(machineId, (key, current) -> {
            int value = Math.max(0, count);
            AtomicInteger atomic = current == null ? new AtomicInteger() : current;
            atomic.set(value);
            return atomic;
        });
    }

    public boolean consumeFailure(String machineId) {
        AtomicInteger counter = failuresByMachine.get(machineId);
        return counter != null && counter.getAndUpdate(value -> value > 0 ? value - 1 : 0) > 0;
    }
}
