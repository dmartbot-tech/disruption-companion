package com.airline.companion.application.ports.out;

public interface PassengerNotificationPort {
    /**
     * Envía notificación al pasajero si es válida según NotificationValidator.
     * Lanza una excepción si el mensaje no pasa la validación.
     */
    void notifyPassenger(String message) throws UnvalidatedContentException;
    
    class UnvalidatedContentException extends Exception {
        public UnvalidatedContentException(String message) {
            super(message);
        }
    }
}
