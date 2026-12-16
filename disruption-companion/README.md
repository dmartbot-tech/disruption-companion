# Disruption Companion

Prototipo Java 21 con Spring Boot: un orquestador de dominio reconcilia eventos operacionales, evalúa reglas y selecciona una opción de reubicación o solicita intervención humana mediante puertos. No existe un endpoint HTTP/JSON ni una integración frontend; los resultados son objetos Java. Véase [API_CONTRACT_FRONTEND.md](../API_CONTRACT_FRONTEND.md) para sus variantes y una propuesta de DTO no implementada.

## Construcción y pruebas

Requisitos: JDK 21 y acceso a los repositorios de dependencias cuando no estén en caché. Desde este directorio:

```sh
./gradlew clean test
```

Gradle usa el wrapper incluido. El informe HTML se genera en [build/reports/tests/test/index.html](build/reports/tests/test/index.html); los resultados XML quedan en `build/test-results/test/`.

También hay configuración Maven; requiere Maven instalado (no se incluye wrapper Maven):

```sh
mvn clean test
```

Maven Surefire genera sus resultados en `target/surefire-reports/`. No se ha comprobado aquí una ejecución Maven. El informe Gradle existente registra 17 pruebas sin fallos ni omisiones, de las cuales ocho son escenarios en `DisruptionCompanionScenariosTest`; el resultado corresponde a esa ejecución guardada, no garantiza ejecuciones posteriores. Los ocho escenarios cubren:

1. Escalado por menor de edad, pese a existir opción sin cargo, con comprobación de eventos y reglas.
2. Reubicación automática para un adulto y registro de la clave completada.
3. Timeout simulado, escalado y ausencia de una segunda llamada de reubicación.
4. Rechazo de mensaje sin referencia de política y uso de plantilla segura.
5. Sanitización de PII antes del compositor y comprobación de logs capturados.
6. Rechazo de opciones con plazas insuficientes o baja confianza.
7. Escalado ante solicitud de compensación en el escenario probado.
8. Continuación con contexto parcial cuando solo falta la penalidad y existe el efecto de reubicación sin cargo.

Hay además pruebas de reconciliación, evaluación de políticas, otros escenarios de dominio y arranque de Spring. Las pruebas utilizan fixtures y mocks; no verifican servicios externos reales.

## Comportamiento y límites

- El selector toma la primera opción con confianza `HIGH`, diferencia de tarifa cero, suficientes plazas y referencia de política no vacía, excluyendo `REFUND`; se validan después la sintaxis de la referencia y otros datos necesarios para la notificación.
- Los eventos y las fuentes degradadas se recuperan por métodos separados del puerto, no como snapshot atómico. La implementación de ejemplo identifica `LEGACY_MIRROR` como degradada.
- El motor usa reglas conocidas y sus fechas de vigencia. `PolicyRule` no tiene identificador de versión de política; su reconocimiento de sustituciones es limitado. El `policyRef` de una opción solo se comprueba por sintaxis y mediante igualdad con la plantilla esperada, no contra un catálogo de políticas ni contra una versión verificada.
- La clave de idempotencia se calcula con SHA-256 sobre reserva, segmentos en orden, opción y referencia de política. El store incluido usa un `ConcurrentHashMap` con reserva atómica dentro de la instancia: es en memoria, no durable ni distribuido. No protege entre reinicios ni instancias.
- Si la acción devuelve `false` o lanza una excepción de ejecución, el orquestador marca `INDETERMINATE_TIMEOUT`, solicita un caso humano y devuelve `EscalatedToHuman` con `status=INDETERMINATE_TIMEOUT` en la evidencia. Una repetición con la misma clave indeterminada o en curso devuelve `IndeterminateFailure` sin repetir la acción; una clave completada devuelve `AutoRebooked`.
- Los mensajes aceptados deben coincidir exactamente con la plantilla determinística construida para la opción, la puerta y el estado. Se aplica fallback a esa plantilla si el compositor falla o produce otro texto. El contexto enviado al compositor se sanitiza; esto no equivale a una garantía general de privacidad de todos los sistemas externos.
- Hay un adaptador de datos mock y un compositor basado en plantilla. No hay implementación real de los puertos de reubicación, casos humanos o notificación, ni integración real de IA o LLM. No hay despliegue productivo implementado.