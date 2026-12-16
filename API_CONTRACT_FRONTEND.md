# Contrato para frontend: estado actual y propuesta

## Estado de integración

No hay endpoint HTTP, contrato JSON ni serialización de resultados implementados. El punto de entrada actual es el método Java `DisruptionCompanionOrchestrator.handleDisruption(String bookingId, boolean compensationRequested)`, que devuelve un `CompanionOutcome`. Tampoco hay una aplicación frontend integrada. La aplicación Spring Boot existente no expone este método como API.

## Resultados Java existentes

`CompanionOutcome` es una interfaz sellada. Sus implementaciones son clases Java con los siguientes accesores, no un objeto común con todos los campos:

| Variante | Propiedades reales | Significado |
| --- | --- | --- |
| `AutoRebooked` | `idempotencyKey(): String` | La acción informó éxito o la clave ya estaba marcada `COMPLETED`. |
| `EscalatedToHuman` | `reason(): String`, `evidence(): String`, `preferredOptionId(): String` | Se solicitó crear un caso humano; el identificador de opción puede ser una cadena vacía si no se seleccionó ninguna. |
| `NoActionNeeded` | Ninguna | No se encontró contexto o no hay derecho a reubicación ni efecto que requiera aprobación. |
| `IndeterminateFailure` | `reason(): String` | No puede devolverse un resultado concluyente para el flujo, por ejemplo por validación de notificación o una solicitud ya en curso/indeterminada. |

Ninguna variante tiene una propiedad `status` en Java. `evidence` es texto, no un objeto estructurado. La creación del caso humano se invoca mediante un puerto; este proyecto no incluye una integración real con un sistema de casos.

## Propuesta de DTO JSON (no implementada)

Si se implementa una API, esta es una propuesta para mapear **explícitamente** cada variante; no es la serialización automática de las clases ni un contrato actualmente disponible. `status` sería un discriminador añadido por el DTO o su mapeador, no una propiedad existente del dominio. Los campos pertenecen únicamente a la variante indicada:

| `status` propuesto | Campos adicionales propuestos |
| --- | --- |
| `AutoRebooked` | `idempotencyKey`: string |
| `EscalatedToHuman` | `reason`: string, `evidence`: string, `preferredOptionId`: string |
| `NoActionNeeded` | Ninguno |
| `IndeterminateFailure` | `reason`: string |

Ejemplo **ilustrativo**, sin clave real:

```json
{
  "status": "AutoRebooked",
  "idempotencyKey": "<hash SHA-256>"
}
```

No existen aún el DTO, el mapeador, el endpoint, códigos HTTP ni reglas de versionado implementados. La exposición de la clave y la información de evidencia debe revisarse antes de definir una API real.

## Timeout, repetición e idempotencia

- Si la acción de reubicación devuelve `false` o lanza una excepción de ejecución, el orquestador marca la clave `INDETERMINATE_TIMEOUT`, solicita un caso humano y devuelve `EscalatedToHuman` con `reason` igual a `503 UPSTREAM_TIMEOUT` y `evidence` que incluye `status=INDETERMINATE_TIMEOUT`. La excepción puede tener otra causa: el código la trata igualmente como indeterminada.
- En una repetición con esa misma clave indeterminada o en curso, devuelve `IndeterminateFailure` con el motivo `Rebooking already in progress or indeterminate`, sin ejecutar de nuevo la acción. Si la clave está `COMPLETED`, devuelve `AutoRebooked` sin repetir la acción. Estas garantías dependen del store utilizado y de que se alcance esa etapa del flujo.
- La clave es un SHA-256 hexadecimal calculado a partir del identificador de reserva, la lista ordenada de identificadores de segmentos, el identificador de opción y su `policyRef`, con longitudes codificadas para delimitar los valores. No es una clave secreta ni una versión de política verificada.
- El store incluido usa memoria local y reserva atómica dentro de su instancia; no es durable ni distribuido. Un reinicio o varias instancias no comparten su estado, por lo que no proporciona idempotencia global.

## Límites relevantes para la integración

- Los eventos y las fuentes degradadas se consultan mediante métodos separados; no forman un snapshot atómico.
- Las reglas no tienen identificador de versión de política. La sustitución de reglas es limitada y no verifica versiones de un catálogo. El `policyRef` de la opción se comprueba por sintaxis y por igualdad con la plantilla de notificación, no contra un catálogo de políticas.
- La validación exige que el mensaje coincida exactamente con la plantilla determinística para los datos suministrados; un mensaje diferente se reemplaza por esa plantilla. Se sanitiza el contexto antes de entregarlo al compositor. El adaptador incluido no llama a IA ni a modelos externos.
- Hay puertos para reubicación, casos humanos y notificaciones, pero no adaptadores reales de esas acciones. Los datos operacionales de ejemplo son mocks. No hay despliegue productivo implementado.

Para compilación y pruebas, véase [disruption-companion/README.md](disruption-companion/README.md).
