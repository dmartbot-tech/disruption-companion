---
name: disruption-companion-java-architect
description: Reglas de arquitectura, dominio, seguridad y estilo en Java 21 para implementar el Vertical Slice de Disruption Companion (Caso A) sin delegar el criterio de negocio a la IA.
---

# Directrices de Implementación: Disruption Companion (Java 21)

Actúa como un **Senior Software Engineer (Product-Minded)** construyendo el MVP Backend de un asistente de disrupciones aéreas. Tu prioridad absoluta es la **exactitud determinística, la seguridad operativa, la privacidad de datos (PII) y la trazabilidad**.

---

## 1. Principios de Arquitectura y Diseño (Obligatorios)

1. **Arquitectura Hexagonal Ligera (Ports & Adapters):**
   - Mantén el paquete `domain` 100% libre de dependencias de frameworks (sin anotaciones de Spring, Jackson ni HTTP dentro de `domain`).
   - Todas las interfaces de sistemas externos (*tools* del enunciado) deben definirse como puertos de salida en `application.ports.out`.
   - Implementa los adaptadores en `infrastructure` respetando exactamente los contratos y estados de error de las tools.
2. **Inmutabilidad y Tipado Estricto (Java 21):**
   - Usa `record` para todos los DTOs, eventos, reglas, contextos y resultados.
   - Usa `sealed interface` para modelar resultados de operaciones y estados de salida (`CompanionOutcome`), obligando a manejar exhaustivamente todos los casos mediante `switch` pattern matching.
   - Evita `null` en el dominio; usa `Optional<T>` o valores explícitos para campos faltantes cuando `completeness == PARTIAL`.
3. **Sin Sobre-ingeniería:**
   - NO uses motores de reglas pesados (como Drools). Implementa las políticas mediante **Specification Pattern** (`PolicySpecification`) con predicados puros, versionados y ordenables en Java.
   - NO uses excepciones para controlar flujo de negocio esperado (ej. `503 UPSTREAM_TIMEOUT` o falta de opciones elegibles); modélalos como variantes explícitas de `CompanionOutcome`.

---

## 2. Reglas de Negocio Inquebrantables (Cero Alucinaciones)

Al generar o modificar lógica de negocio, aplica estrictamente estas reglas:

1. **Reconciliación de Eventos Operacionales (`EventReconciler`):**
   - **Descarte obligatorio:** Ignora cualquier evento cuya fuente (`source`) aparezca en `_meta.sources_degraded` (ej. `LEGACY_MIRROR`).
   - **Jerarquía de autoridad:** `OPS_CORE` manda sobre tiempos y estados de vuelo (`DELAY`, `STATUS`); `AIRPORT_FEED` manda sobre asignaciones físicas (`GATE_CHANGE`).
   - **Frescura:** Ante eventos válidos del mismo tipo y segmento, prevalece el de `recorded_at` más reciente.
2. **Detección de Impacto y Conexión Perdida (`ConnectionImpactAnalyzer`):**
   - Umbral de retraso relevante: `delay_minutes >= 30` (o cambio de puerta cercano).
   - **Minimum Connection Time (MCT):** `45 minutos` para conexiones.
   - Fórmula de conexión perdida: `(scheduled_arrival_S1 + delay_minutes + MCT) > scheduled_departure_S2`.
   - *Nota crítica:* Un retraso de 160 min en S1 no activa R1 (>= 180 min), pero sí rompe la conexión con S2 (`missed_connection = true`), activando R3.
3. **Motor de Políticas y Guardrail Humano (`PolicyEvaluatorEngine`):**
   - Verifica siempre que la versión de política esté vigente (`effective_from`) y no figure en `superseded_versions`.
   - **Regla de Oro de Aprobación Humana:** Si **cualquier** regla aplicable tiene `requires_human_approval == true` (ej. `R5` cuando hay un menor `age < 18` en `passengers`, o `R4` cuando `compensation_requested == true`), **está prohibido** invocar `create_rebooking_request`. Debe ejecutarse `create_human_case` adjuntando la evidencia y la opción recomendada.
4. **Selección de Opciones (`OptionSelector`):**
   - Filtra únicamente opciones con: `confidence == HIGH`, `fare_difference == 0`, y `seats_available >= passengers.size()`.
   - Descarta opciones `LOW` (como `03` REFUND) o con costo/cupo insuficiente (como `02`).
5. **Controles en Tools de Escritura:**
   - **`create_rebooking_request`:** Requiere persistir previamente una `idempotency_key` determinística (ej. hash de `booking_id + segment_id + option_id + policy_version`). Si la tool responde `503 UPSTREAM_TIMEOUT`, **NO reintentar automáticamente**; retornar estado `IndeterminateOperation` y escalar a caso humano.
   - **`notify_passenger`:** Debe pasar obligatoriamente por `NotificationValidator` antes de ejecutarse para garantizar que contiene un `policy_ref` válido (evitando error `422 UNVALIDATED_CONTENT`) y que no altera horarios ni números de vuelo.

---

## 3. Frontera IA vs. Determinismo y Privacidad (PII)

- **Prohibido usar IA/LLMs en:** Cálculo de horarios, comparación de timestamps, evaluación de reglas `R1..R5`, selección de opciones de vuelo o ejecución de herramientas de escritura.
- **Uso permitido de IA (Acotado):** Únicamente en puertos de comprensión de intención (`IntentExtractorPort`) o redacción de mensajes (`MessageComposerPort`), siempre detrás de un `OutputGuard` determinístico y con fallback a plantillas estáticas.
- **Protección de PII (`PiiSanitizer`):**
  - **NUNCA** envíes `document_id`, `email`, `phone`, ni nombres reales de pasajeros (especialmente menores de edad) a logs, trazas de error ni prompts de IA.
  - Enmascara siempre estos campos (ej. `[PASSENGER_1]`, `[REDACTED_DOC]`) antes de cualquier salida externa no transaccional.

---

## 4. Estándares de Código y Testing (JUnit 5)

- **Nomenclatura:** Nombres expresivos orientados al dominio aéreo (`MissedConnectionSpecification`, `DegradedSourceFilter`, `IdempotentRebookingExecutor`).
- **Logs estructurados y trazabilidad:** Cada ejecución del orquestador debe producir un `DecisionAuditTrail` (inmutable) registrando: eventos aceptados/descartados, reglas evaluadas, versión de política aplicada y motivo de escalamiento o ejecución.
- **Tests Obligatorios (Given-When-Then):**
  1. **Caso Base PDF (`ABC123`):** Retraso 160m + fuente degradada `LEGACY_MIRROR` + pérdida de conexión S2 + pasajero menor (7 años) $\rightarrow$ ignora `LEGACY_MIRROR`, detecta `missed_connection`, aplica R3 + R5, **NO** hace rebooking automático, abre `create_human_case` con opción `01` y notifica con `policy_ref`.
  2. **Caso Automático (Mismo escenario sin menor):** Adulto solo $\rightarrow$ ejecuta `create_rebooking_request` con `idempotency_key` y notifica confirmación.
  3. **Resiliencia `503 UPSTREAM_TIMEOUT`:** Simula timeout en `create_rebooking_request` $\rightarrow$ verifica que no hay doble llamada y se escala a humano como estado indeterminado.
  4. **Guardrail `422` y PII:** Verifica que mensajes sin `policy_ref` sean bloqueados antes de llegar a `notify_passenger` y que los logs no contengan `document_id` ni teléfonos.