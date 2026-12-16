package com.airline.companion.application.ports.out;

public interface IdempotencyStorePort {
    enum Status { IN_PROGRESS, INDETERMINATE_TIMEOUT, COMPLETED }

    /** Reserva la clave de forma atómica y durable antes de efectuar la escritura externa. */
    boolean tryBegin(String idempotencyKey);
    void markIndeterminate(String idempotencyKey);
    void markCompleted(String idempotencyKey);
    Status getStatus(String idempotencyKey);
}
