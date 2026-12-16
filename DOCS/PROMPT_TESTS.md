Actúa como un Senior Java Software Engineer. Necesito que generes una suite completa de tests unitarios en JUnit 5 (`DisruptionCompanionTest.java`) para validar la lógica de negocio y los guardrails de mi aplicación "Disruption Companion", y que te asegures de que el código de negocio emita logs estructurados claros durante su ejecución para poder auditar cada paso.

### Instrucciones de implementación:
1. Revisa mi estructura actual de clases en `src/main/java` (orquestador, reconciliador de eventos, analizador de impacto/conexiones, motor de políticas/reglas, sanitizador PII, validadores de notificación y puertos/adaptadores).
2. Si falta alguna traza de log importante en las clases de dominio o aplicación, agrega logs (`SLF4J` / `Logger` o salida estructurada en consola) en nivel `INFO`, `WARN` y `ERROR` que indiquen explícitamente:
   - Qué eventos se descartaron (ej. fuente degradada `LEGACY_MIRROR` o timestamp antiguo) y cuál se consolidó (`OPS_CORE` / `AIRPORT_FEED`).
   - El cálculo de pérdida de conexión (`missed_connection` con hora estimada de llegada vs. salida del siguiente tramo y MCT).
   - Qué reglas de política hicieron match (ej. `R1`..`R5`) y si `requires_human_approval` es `true` o `false`.
   - Qué opción de rebooking fue seleccionada o descartada (validando `seats_available`, `fare_difference` y `confidence`).
   - El uso de `idempotency_key` antes de operaciones de escritura y el manejo de errores (`503` indeterminado o `422` por falta de `policy_ref`).
   - La confirmación de enmascaramiento de PII (`document_id`, `email`, `phone`) antes de invocar cualquier capa de redacción/IA o escribir logs.
   - Si el contexto venía `PARTIAL` y por qué el campo faltante fue o no bloqueante.

3. Genera los siguientes 8 tests unitarios en `DisruptionCompanionTest.java` usando JUnit 5 (y Mockito si aplica para simular respuestas/errores de los puertos):
   - **Test 1 (`shouldEscalateToHumanWhenMinorInGroupDespiteEligibleNoFeeRebook`)**: Caso base exacto `ABC123` (adulto + menor de 7 años, retraso 160m en `OPS_CORE`, evento contradictorio `ON_TIME` en `LEGACY_MIRROR` degradado, conexión perdida en LIM). Debe descartar `LEGACY_MIRROR`, detectar `missed_connection` (activa `R3`), detectar al menor (activa `R5` -> `requires_human_approval = true`), NO llamar a `create_rebooking_request`, llamar a `create_human_case` adjuntando la opción `01` (costo 0, 4 asientos, HIGH) y llamar a `notify_passenger` con `policy_ref: POL-DELAY-2026-03` y puerta `24`.
   - **Test 2 (`shouldAutoRebookWhenAllPassengersAreAdultsAndNoHumanRuleTriggered`)**: Mismo retraso y conexión perdida, pero solo viaja el pasajero adulto. Debe persistir `idempotency_key`, ejecutar `create_rebooking_request` con opción `01`, NO crear caso humano y notificar al pasajero con `policy_ref`.
   - **Test 3 (`shouldHandleUpstreamTimeout503WithoutDuplicateRetryAndEscalate`)**: Caso automático donde `create_rebooking_request` falla con `503 UPSTREAM_TIMEOUT`. Debe registrar estado indeterminado sin reintentar con nueva clave y escalar a `create_human_case`.
   - **Test 4 (`shouldRejectNotificationIfPolicyRefIsMissingAndUseSafeFallback`)**: Simula que el compositor de mensajes genera un texto sin `policy_ref`. El guardrail debe interceptarlo antes de `notify_passenger`, aplicar una plantilla estática segura con `policy_ref` válido y completar el envío.
   - **Test 5 (`shouldMaskPiiBeforeCallingAiOrWritingLogs`)**: Verifica que `document_id`, `email` y `phone` estén enmascarados en el payload enviado al compositor de mensajes y que no aparezcan en texto plano en los logs capturados.
   - **Test 6 (`shouldRejectOptionsWithInsufficientSeatsOrLowConfidence`)**: Reserva de 2 pasajeros donde solo hay opciones con 1 asiento (`seats_available: 1`) o confianza `LOW`. Debe rechazarlas y escalar a humano.
   - **Test 7 (`shouldEscalateWhenCashCompensationIsRequested`)**: Adulto solo con retraso >= 180m (`R1`), pero solicitando compensación en efectivo (`compensation_requested = true`, activa `R4`). Debe detener el auto-rebooking y escalar a humano.
   - **Test 8 (`shouldContinueNormallyWhenPartialContextMissingFieldIsNotBlocking`)**: `get_trip_context` con `completeness = "PARTIAL"` y `missing_fields = ["fare_conditions.change_penalty_amount"]`. Debe registrar advertencia y continuar sin fallar porque aplica `REBOOK_NO_FEE`.

4. Al terminar, ejecuta los tests (`mvn test` o `./gradlew test`) y muéstrame la salida completa de la consola con todos los logs generados para verificar que cada escenario pasa y es trazable.