package com.airline.companion.application.ports.out;

import com.airline.companion.domain.model.RebookingOption;

public interface RebookingActionPort {
    /**
     * Ejecuta acción de rebooking con la opción y la clave de idempotencia.
     * Retorna true si fue exitoso (201 OK).
     * Retorna false si hubo timeout (503 UPSTREAM_TIMEOUT).
     */
    boolean createRebookingRequest(RebookingOption option, String idempotencyKey);
}
