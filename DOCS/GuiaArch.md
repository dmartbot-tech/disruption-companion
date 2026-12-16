disruption-companion/
├── README.md                          # Entregable 2 (Máx. 2 páginas)
├── AI_USAGE_NOTE.md                   # Entregable 3 (Máx. 1 página)
├── API_CONTRACT_FRONTEND.md           # Especificación de capa complementaria (UI/API)
├── pom.xml
└── src/
    ├── main/java/com/airline/companion/
    │   ├── domain/
    │   │   ├── model/                 # Java Records inmutables (Contratos y Estado)
    │   │   │   ├── BookingContext.java
    │   │   │   ├── Passenger.java
    │   │   │   ├── FlightSegment.java
    │   │   │   ├── OperationalEvent.java
    │   │   │   ├── ConsolidatedSegmentState.java
    │   │   │   ├── PolicyRule.java
    │   │   │   ├── RebookingOption.java
    │   │   │   └── DisruptionAssessment.java
    │   │   │
    │   │   ├── service/               # Lógica de negocio pura (Determinística)
    │   │   │   ├── EventReconciler.java          # Filtra degradados y ordena timestamps
    │   │   │   ├── ConnectionImpactAnalyzer.java # Calcula retraso real y MCT (missed connection)
    │   │   │   └── OptionSelector.java         # Filtra por seats, fare_difference y confidence
    │   │   │
    │   │   ├── policy/                # Patrón Specification para Reglas (R1..R5)
    │   │   │   ├── PolicySpecification.java      # Interfaz funcional
    │   │   │   ├── PolicyEvaluatorEngine.java    # Evalúa reglas vigentes y consolida derechos
    │   │   │   └── rules/
    │   │   │       ├── DelayOver180Rule.java     # R1
    │   │   │       ├── MealVoucherRule.java      # R2
    │   │   │       ├── MissedConnectionRule.java # R3
    │   │   │       ├── CashCompensationRule.java # R4 (requires_human_approval = true)
    │   │   │       └── MinorInGroupRule.java     # R5 (requires_human_approval = true)
    │   │   │
    │   │   ├── guardrail/             # Controles de seguridad y privacidad
    │   │   │   ├── PiiSanitizer.java             # Enmascara DNI, email, teléfono
    │   │   │   └── NotificationValidator.java    # Valida policy_ref y fidelidad antes de enviar
    │   │   │
    │   │   └── outcome/               # Sealed Interfaces (Result Pattern)
    │   │       └── CompanionOutcome.java         # permits AutoRebooked, EscalatedToHuman, NoActionNeeded, IndeterminateFailure
    │   │
    │   ├── application/               # Caso de Uso / Orquestador Principal
    │   │   ├── ports/out/             # Interfaces (Ports) hacia las Tools del enunciado
    │   │   │   ├── TripContextPort.java
    │   │   │   ├── OperationalEventsPort.java
    │   │   │   ├── PolicyRulesPort.java
    │   │   │   ├── EligibleOptionsPort.java
    │   │   │   ├── RebookingActionPort.java
    │   │   │   ├── HumanCasePort.java
    │   │   │   ├── PassengerNotificationPort.java
    │   │   │   ├── IdempotencyStorePort.java
    │   │   │   └── MessageComposerPort.java      # Puerto para redacción IA / Fallback
    │   │   │
    │   │   └── DisruptionCompanionOrchestrator.java # Flujo completo paso a paso
    │   │
    │   └── infrastructure/            # Adaptadores (Mocks del caso base + IA mock/stub)
    │       ├── mock/
    │       │   ├── MockAirlineToolsAdapter.java  # Implementa los JSON exactos del PDF (ABC123)
    │       │   └── InMemoryIdempotencyStore.java
    │       └── ai/
    │           └── GuardedMessageComposerAdapter.java # Simula LLM + Fallback determinístico
    │
    └── test/java/com/airline/companion/
        └── DisruptionCompanionTest.java   # Suite de validación de escenarios críticos