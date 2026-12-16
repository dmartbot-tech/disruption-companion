package com.airline.companion.infrastructure.mock;

import com.airline.companion.application.ports.out.IdempotencyStorePort;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryIdempotencyStore implements IdempotencyStorePort {
    private final Map<String, Status> keys = new ConcurrentHashMap<>();

    @Override
    public boolean tryBegin(String idempotencyKey) {
        return keys.putIfAbsent(idempotencyKey, Status.IN_PROGRESS) == null;
    }

    @Override
    public void markIndeterminate(String idempotencyKey) {
        keys.replace(idempotencyKey, Status.IN_PROGRESS, Status.INDETERMINATE_TIMEOUT);
    }

    @Override
    public void markCompleted(String idempotencyKey) {
        keys.replace(idempotencyKey, Status.IN_PROGRESS, Status.COMPLETED);
    }

    @Override
    public Status getStatus(String idempotencyKey) {
        return keys.get(idempotencyKey);
    }
}