# Rol y Objetivo
Actúa como un Senior Software Engineer especializado en Java 21, Arquitectura Hexagonal y diseño de sistemas seguros con guardrails para IA.
Tu tarea es implementar el **Vertical Slice técnico (Track Backend/Integración)** del proyecto **"Disruption Companion"**.

# Lectura Obligatoria de Contexto (Fuente de Verdad)
Antes de escribir código, lee y analiza los siguientes archivos en el workspace para alinear cada decisión técnica:
1. `GuiaArch.md`: Estructura de paquetes (Hexagonal), patrones de diseño (Specification, Strategy, Result/Sealed Interfaces) y decisiones técnicas.
2. `SKILL.md`: Reglas de negocio, criterios de evaluación y guardrails obligatorios.
3. `TABLA.md`: Clasificación exacta de qué pasos son `Determinístico`, `AI-assisted` y `Human`, junto con sus controles y fallbacks.
4. `README.md`: Diagrama de flujo Mermaid y supuestos explícitos (MCT = 45 min, umbral de retraso relevante >= 30 min, jerarquía de fuentes, manejo de datos parciales y privacidad PII).

# Requerimientos Técnicos y Stack
- **Lenguaje y Build:** Java 21 puro con Maven (`pom.xml`) y JUnit 5 + AssertJ (evita frameworks pesados innecesarios como Spring Boot completo si no hace falta, o mantén la inyección de dependencias manual/limpia en el dominio para que los tests corran en milisegundos).
- **Inmutabilidad y Tipos Modernos:** Usa `Java Records` para todos los DTOs, contratos de herramientas y estados de dominio. Usa `Sealed Interfaces` para modelar los resultados del orquestador (`CompanionOutcome`).

# Reglas de Negocio y Contratos Exactos a Implementar
Implementa los puertos (`ports/out`) y adaptadores mock (`infrastructure/mock`) respetando los contratos exactos de las tools:

1. **`get_trip_context(booking_id)`**:
   - Caso base `"ABC123"`: Pasajeros `P1` (María Silva, ADULT, GOLD, con `document_id`, `email`, `phone`) y `P2` (Tomás Silva, CHILD, `age: 7`).
   - Segmentos: `S1` (LA500 SCL->LIM, 14:30 - 17:55) y `S2` (LA2410 LIM->MEX, 19:05 - 23:40).
   - Tarifa `LIGHT` (`changeable: true`, `refundable: false`).
   - `_meta`: `completeness: "PARTIAL"`, `missing_fields: ["fare_conditions.change_penalty_amount"]`.
   - *Regla:* El sistema NO debe fallar por el campo faltante, ya que para rebooking sin costo (`REBOOK_NO_FEE`) no es bloqueante.

2. **`get_operational_events(segment_ids)`**:
   - `E-1001` (S1): `DELAY`, `new_departure: "17:10"`, `delay_minutes: 160`, `source: "OPS_CORE"`, `recorded_at: "2026-09-15T10:48:00Z"`.
   - `E-1007` (S1): `GATE_CHANGE`, `gate: "24"`, `source: "AIRPORT_FEED"`, `recorded_at: "2026-09-15T10:55:00Z"`.
   - `E-1012` (S1): `STATUS`, `status: "ON_TIME"`, `source: "LEGACY_MIRROR"`, `recorded_at: "2026-09-15T09:30:00Z"`.
   - `E-2003` (S2): `STATUS`, `status: "SCHEDULED"`, `source: "OPS_CORE"`, `recorded_at: "2026-09-15T10:48:00Z"`.
   - `_meta`: `sources_degraded: ["LEGACY_MIRROR"]`.
   - *Regla (`EventReconciler`):* Descartar `LEGACY_MIRROR` por estar en `sources_degraded` y ser obsoleta. Consolidar para `S1` el retraso de 160 min y la puerta 24.

3. **Cálculo de Impacto (`ConnectionImpactAnalyzer`)**:
   - Calcular nueva llegada estimada de `S1` (`17:10 + 3h25m = 20:35`).
   - Comparar contra salida de `S2` (`19:05`) considerando `MCT = 45 minutos`.
   - Resultado determinístico: `missed_connection = true`.

4. **`get_policy_rules("DELAY")` y Motor de Reglas (`PolicyEvaluatorEngine` - Specification Pattern)**:
   - Versión vigente: `POL-DELAY-2026-03` (validar vigencia y descartar `superseded_versions`).
   - Reglas:
     - `R1`: `delay_minutes >= 180` -> `REBOOK_NO_FEE` (human: false)
     - `R2`: `delay_minutes >= 240 AND international` -> `MEAL_VOUCHER` (human: false)
     - `R3`: `missed_connection == true` -> `REBOOK_NO_FEE` (human: false)
     - `R4`: `compensation_requested == true` -> `CASH_COMPENSATION` (human: true)
     - `R5`: `group_includes_minor == true` -> `PRIORITY_HANDLING` (human: true)
   - *Resultado caso ABC123:* Aplican `R3` (otorga `REBOOK_NO_FEE`) y `R5` (porque Tomás tiene 7 años -> obliga a `requires_human_approval = true`).

5. **`get_eligible_options(trip_context)` (`OptionSelector`)**:
   - `01`: REBOOK LA2412 (2026-09-16 08:15), `fare_difference: 0`, `seats_available: 4`, `policy_ref: "POL-DELAY-2026-03"`, `confidence: "HIGH"`.
   - `02`: REBOOK LA2450, `fare_difference: 180000`, `seats_available: 1`, `confidence: "MEDIUM"`.
   - `03`: REFUND, `confidence: "LOW"`.
   - *Regla:* Seleccionar únicamente opción `01` (`confidence == HIGH`, `fare_difference == 0` y `seats_available >= total_passengers (2)`).

6. **Guardrails y Tools de Escritura**:
   - **`PiiSanitizer`**: Enmascara `document_id`, `email`, `phone` y nombres reales antes de pasar contexto al `MessageComposerPort` (capa AI-assisted) o logs.
   - **Bifurcación de Acción**:
     - Si `requires_human_approval == true`: **NO** invocar `create_rebooking_request`. Invocar `create_human_case(reason, evidence)` adjuntando la evidencia verificada y la opción `01` pre-seleccionada.
     - Si `requires_human_approval == false`: Persistir `idempotency_key` en `IdempotencyStorePort` e invocar `create_rebooking_request(option, idempotency_key)`. Si retorna `503 UPSTREAM_TIMEOUT`, marcar estado como `INDETERMINATE_TIMEOUT` (sin reintentar ciegamente) y escalar a `create_human_case`.
   - **`notify_passenger(message)`**: Protegido por `NotificationValidator` (Output Guard determinístico) que verifica que el mensaje contenga el `policy_ref` válido (`POL-DELAY-2026-03`) antes de enviar, evitando el error `422 UNVALIDATED_CONTENT`.

# Entregables de Código a Generar
1. Estructura completa de paquetes en `src/main/java/com/airline/companion/` siguiendo `GuiaArch.md`.
2. Archivo `API_CONTRACT_FRONTEND.md` en la raíz del proyecto especificando el contrato JSON de salida (`CompanionOutcome`) y los estados visuales que consumiría la capa complementaria (Frontend).
3. Suite de tests exhaustiva en `src/test/java/com/airline/companion/DisruptionCompanionTest.java` que valide 5 escenarios clave:
   - **Test 1 (Caso Base PDF `ABC123`):** Retraso 160m + fuente degradada descartada + conexión perdida + menor de edad -> Escala a `create_human_case` con opción `01`, NO ejecuta rebooking automático, y notifica con `policy_ref`.
   - **Test 2 (Happy Path Automático):** Mismo escenario de retraso y conexión perdida, pero solo pasajeros adultos -> Ejecuta `create_rebooking_request` con `idempotency_key` y notifica éxito.
   - **Test 3 (Resiliencia ante `503 UPSTREAM_TIMEOUT`):** Simula fallo 503 en `create_rebooking_request` -> Verifica que se guarda estado indeterminado, no duplica llamadas y escala a `create_human_case`.
   - **Test 4 (Output Guard / Fallo LLM):** Simula que el compositor IA omite el `policy_ref` o alucina un vuelo -> El `NotificationValidator` lo bloquea y activa el fallback de plantilla determinística segura.
   - **Test 5 (Privacidad PII):** Verifica que `PiiSanitizer` elimina `document_id`, `email` y `phone` antes de invocar el adaptador de IA.

# Instrucciones de Ejecución
1. Lee primero los archivos `.md` del repositorio.
2. Genera el `pom.xml` y todo el código fuente limpio, modular y bien comentado (coment