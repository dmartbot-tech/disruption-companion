# AI Usage & Decision Note — Disruption Companion

## 1. Herramientas de IA Utilizadas y Propósito
El desarrollo de este vertical slice combinó asistencia de IA en análisis, documentación y generación de código, manteniendo siempre la dirección técnica y validación bajo control humano:

* **Gemini:** Análisis del problema de negocio, descomposición de las ambigüedades del enunciado, definición de supuestos operacionales (MCT, jerarquía de fuentes, frontera IA vs. determinismo) y diseño de la Arquitectura Hexagonal y el diagrama de flujo.
* **GitHub Copilot / Agente de código (Skills):** Asistencia en la implementación de boilerplate en Java 21 (records, puertos de salida, mocks del caso base), estructuración de tests unitarios con JUnit 5/Mockito y refactorización iterativa.
* **NotebookLM:** Consolidación de la documentación del desafío y apoyo en la estructuración del guion/soporte visual para la defensa de 10 minutos ante el comité.

---

## 2. Outputs Aceptados, Modificados o Rechazados (y Validación)

| Área / Output | Acción | Razón y Validación |
| :--- | :--- | :--- |
| **Estructura Hexagonal (`Ports & Adapters`) y Java Records** | **Aceptado** | Desacopla correctamente el dominio de los contratos de las *tools* (`get_trip_context`, etc.) y evita efectos secundarios mediante inmutabilidad. Validado con compilación limpia y suite de 17 tests. |
| **Separación de resultados (`CompanionOutcome`) y casos borde** | **Modificado / Corregido** | La primera iteración generada por IA agrupaba `CompanionOutcome` de forma acoplada y no cubría completamente el manejo de `503 UPSTREAM_TIMEOUT` ni el cruce de medianoche en `EventReconciler`. Se refactorizó y se añadieron tests específicos (`shouldResolveDepartureTimeUsingScheduledDateAcrossMidnight` y `shouldHandleUpstreamTimeout503WithoutDuplicateRetryAndEscalate`). |
| **Reglas `R4` / `R5` y vigencia de políticas** | **Modificado** | Se ajustó el `PolicyEvaluatorEngine` para garantizar que `R4` (compensación) y `R5` (menor en grupo) se evalúen de forma independiente y respeten reglas derogadas (`superseded`) o futuras (`not_yet_effective`). |
| **Uso de un LLM autónomo para decidir reglas de negocio** | **Rechazado** | Descartado por riesgo de alucinaciones, costo por interacción, latencia y dificultad para auditar decisiones críticas (como reemitir reservas o ignorar menores de edad). Se reemplazó por un motor determinístico (*Specification Pattern*). |

**Método de validación:** Todos los outputs de código fueron verificados mediante ejecución real (`gradle test`, **17/17 tests aprobados**) e inspección de logs estructurados confirmando el descarte de `LEGACY_MIRROR`, la aplicación de `R3`/`R5`, el enmascaramiento de PII y el fallback seguro ante falta de `policy_ref`.

---

## 3. Decisiones Tomadas Personalmente
* **Elección del Track Backend/Integración:** Priorizar el núcleo de exactitud de datos, evaluación de políticas y seguridad en escrituras de alto impacto antes que la capa visual.
* **Resolución de ambigüedades de negocio:** Definir el umbral de retraso relevante ($\ge 30$ min), el MCT de 45 min para `LIM`, la jerarquía de confiabilidad (`OPS_CORE` > `AIRPORT_FEED` > descartar `LEGACY_MIRROR`) y la no-interrupción ante datos parciales no bloqueantes (`change_penalty_amount`).
* **Frontera de IA en producción:** Reservar los modelos de IA únicamente para tareas donde aportan valor real sin riesgo transaccional (clasificación rápida de intención/tono del pasajero y redacción empática bajo *Output Guard* determinístico), nunca para ejecutar cambios de reserva.

---

## 4. Información que NUNCA Entregaría a un Modelo de IA
Por privacidad, cumplimiento normativo y principio de mínimo privilegio, los siguientes datos quedan estrictamente excluidos de cualquier prompt o contexto enviado a LLMs externos (y son interceptados por `PiiSanitizer`):
* **PII de pasajeros (adultos y especialmente menores de edad):** Nombres completos (`María Silva`, `Tomás Silva`), documento de identidad/RUT (`12.345.678-9`), correo electrónico y número telefónico.
* **Credenciales y secretos operativos:** Tokens de autenticación, API keys, cadenas de conexión o certificados internos.
* **Llaves transaccionales y de auditoría interna:** `idempotency_key` en texto plano, identificadores de colas/reglas internas no públicas y trazas de error con volcados de infraestructura.