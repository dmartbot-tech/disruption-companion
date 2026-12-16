# Disruption Companion — Vertical Slice (Track Backend / Integración)

## 1. Problema Entendido y Outcome Esperado

Ante una disrupción de vuelo (retraso, cambio de puerta o pérdida de conexión), los pasajeros enfrentan incertidumbre operativa y suelen saturar el call center. El objetivo de negocio de esta primera versión es **reducir los contactos evitables y la ansiedad del pasajero**, entregando diagnósticos verificados y opciones accionables, **sin exponer información desactualizada ni ejecutar transacciones críticas (reemisiones o compensaciones) sin los controles de política correspondientes**.

* **Track elegido:** **Backend / Integración**. El mayor riesgo del producto reside en reconciliar fuentes contradictorias, calcular impactos en cadena, aplicar reglas versionadas y proteger escrituras de alto impacto. La capa complementaria (Frontend/Experiencia) queda especificada mediante contrato en `API_CONTRACT_FRONTEND.md`.
* **Métricas de éxito (KPIs) propuestas:**
  * *Call Center Deflection Rate:* % de disrupciones elegibles resueltas sin contacto humano.
  * *Zero Unauthorized Actions:* 0% de rebookings automáticos ejecutados cuando aplica restricción humana (ej. menores de edad).
  * *Escalation Readiness:* 100% de casos derivados a `DISRUPTION_L2` con evidencia consolidada y opción candidata pre-validada.

---

## 2. Supuestos Explícitos y Resolución de Ambigüedades

1. **Modificación relevante:** Se considera relevante un retraso $\ge 30$ minutos, una cancelación, un cambio de puerta cercano al embarque o cualquier demora que reduzca la escala por debajo del tiempo mínimo de conexión.
2. **Conexión perdida (`missed_connection`):** Se define un *Minimum Connection Time* (MCT) base de **45 minutos** para conexiones internacionales. Si `(nueva_llegada_tramo_1 + MCT) > salida_tramo_2`, se marca `missed_connection = true` (en `ABC123`: llegada estimada `20:35 + 45m = 21:20 > 19:05`, activando **R3**).
3. **Contradicción entre fuentes:** Se aplica una política determinística de confiabilidad y frescura: (a) se descartan fuentes en `sources_degraded` (`LEGACY_MIRROR` / `E-1012`), (b) prevalece la fuente autoritativa por dominio (`OPS_CORE` para tiempos, `AIRPORT_FEED` para puertas), y (c) desempate por `recorded_at` más reciente.
4. **Datos parciales y visibilidad:** Si `get_trip_context` llega `PARTIAL` (ej. falta `fare_conditions.change_penalty_amount`), el sistema evalúa si el dato bloquea la regla activa; al aplicar `REBOOK_NO_FEE` (R3), no es bloqueante y continúa. Al pasajero solo se le exponen opciones con `confidence == HIGH`, `fare_difference == 0` y cupo suficiente para todo el grupo (`seats_available >= pasajeros`).
5. **Frontera Automático vs. Humano:** Solo se ejecuta `create_rebooking_request` automáticamente si ninguna regla exige aprobación humana y existe opción elegible válida. Si viaja un menor (`R5`, caso `ABC123` con Tomás Silva, 7 años) o se pide compensación (`R4`), se escala obligatoriamente mediante `create_human_case`.

---

## 3. Arquitectura, Patrones y Frontera IA vs. Determinismo

Se implementó una **Arquitectura Hexagonal (Ports & Adapters)** en **Java 21 + Spring Boot + Gradle**, desacoplando el dominio puro de los adaptadores externos (`TripContextPort`, `OperationalEventsPort`, etc.).

```mermaid
flowchart LR
    In[Contexto + Eventos + Reglas] --> Rec[EventReconciler<br/><i>Determinístico</i>]
    Rec --> Imp[ConnectionImpactAnalyzer<br/><i>Determinístico - MCT 45m</i>]
    Imp --> Pol[PolicyEvaluatorEngine<br/><i>Specification Pattern R1-R5</i>]
    Pol --> Gate{¿Aprobación Humana<br/>o Incertidumbre?}
    Gate -- No --> Idem[Idempotency Store SHA-256] --> Rebook[create_rebooking_request]
    Gate -- Sí --> Human[create_human_case + Evidencia]
    Rebook & Human --> PII[PiiSanitizer] --> AI[MessageComposer<br/><i>AI-Assisted / Template</i>]
    AI --> Guard[NotificationValidator<br/><i>Verifica policy_ref</i>] --> Out[notify_passenger]