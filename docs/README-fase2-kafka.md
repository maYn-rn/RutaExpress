# Fase 2: tópicos y clientes Kafka (Caso 3, sección 9 / EP5)

## Tópicos

Los aprovisiona `ms-rutaexpress-kafka-admin` al arrancar (`TopicProvisioner`, declarados en su `application.yml`).
Todos tienen **3 particiones, RF 3 y `min.insync.replicas=2`**.

| Tópico | Key | cleanup.policy | retention.ms | Otras configs |
|---|---|---|---|---|
| `shipments.events` | shipmentId | delete | 432000000 (5 días) | |
| `audit.timeline` | eventId | compact,delete | 1814400000 (21 días) | delete.retention.ms=86400000, min.cleanable.dirty.ratio=0.5 |
| `shipments.events.audit.DLT` | (la del original) | delete | 864000000 (10 días) | |
| `shipments.events.report.DLT` | (la del original) | delete | 864000000 (10 días) | |
| `audit.timeline.audit.DLT` | (la del original) | delete | 864000000 (10 días) | |

El provisioner es idempotente. Por cada tópico registra en el log `[PROVISIONING] Topico CREADO`, `ACTUALIZADO` (solo cambia las configs que difieren, nunca las particiones) u `OMITIDO`.
**Nunca borra tópicos**: si existe un tópico que no está declarado, aparece en el log como `Topico NO DECLARADO (se conserva, no se borra)`.
Si quieres eliminarlos, hazlo a mano:

```
curl.exe -X DELETE http://localhost:8085/topics/<nombre>
```

## Productores

| Servicio | Operación | Publica |
|---|---|---|
| shipments | crear envío / cambiar estado | `ShipmentEvent` en `shipments.events` (key = shipmentId) y `AuditEvent` en `audit.timeline` (key = eventId), con el mismo traceId |
| catalog | crear / modificar / eliminar servicio | `AuditEvent` en `audit.timeline` (key = eventId, entityType SERVICE) |

- Cada servicio concentra su configuración Kafka en una sola clase, `messaging/kafka/config/KafkaConfig`. La key se serializa con StringSerializer y el value con JsonSerializer, sin header `__TypeId__`. El productor usa `acks=all`, `enable.idempotence=true`, `retries=5`, `delivery.timeout.ms=30000`, `linger.ms=5` y `max.block.ms=5000`.
- Los eventos son DTO tipados (`ShipmentEvent`/`ShipmentEventData`, `AuditEvent`/`AuditEventData`) con un enum `EventType`. Cada servicio tiene su propia copia de estas clases: el contrato es el JSON, no las clases.
- Si Kafka falla, la operación sigue adelante, igual que el flujo RabbitMQ. El error queda en el log con el tópico, la key y el eventId.
- El actor de `AuditEvent` sale de los headers `X-Actor-Id`, `X-Actor-Email`, `X-Actor-Role` y `X-Origin-Ip`, que lee `web/ActorContextFilter` (el BFF los enviará en la fase 5). Cuando falta un header se usa `system` para el id y el rol, y `unknown` para el email, la IP y el User-Agent.

### Ejemplo: `audit.timeline` al cambiar un envío de estado

```json
{
  "type": "SHIPMENT_STATUS_CHANGED",
  "eventId": "8c0e…", "timestamp": "2026-12-02T21:31:37.841Z",
  "traceId": "41a2…", "correlationId": "shipment-7",
  "data": {
    "entityType": "SHIPMENT", "entityId": "7", "action": "STATUS_CHANGE",
    "actorId": "system", "actorEmail": "unknown", "actorRole": "system",
    "origin": { "ip": "unknown", "userAgent": "curl/8.9.1", "service": "ms-rutaexpress-shipments" },
    "details": { "before": { "status": "CREADO" }, "after": { "status": "ACEPTADO" } }
  }
}
```

## Política de errores de los consumidores (plantilla para las fases 3 y 4)

La plantilla está en `ms-rutaexpress-shipments`, en
`messaging/kafka/consumer/KafkaConsumerErrorHandlingTemplate.java`, y la cubre `KafkaConsumerErrorHandlingTemplateTest`.
**Todavía no se usa en producción**: no es un `@Configuration` y no crea beans.

1. **Deserialización**: `ErrorHandlingDeserializer` envuelve a `JsonDeserializer`, configurado con `VALUE_DEFAULT_TYPE` (la clase del evento), `USE_TYPE_INFO_HEADERS=false` y `TRUSTED_PACKAGES` limitado al paquete local de eventos. Un JSON roto no bloquea el consumidor: el mensaje va a la DLT con sus bytes originales.
2. **Reintentos**: `DefaultErrorHandler` con `FixedBackOff(1000, 2)`, es decir, 1 intento más 2 reintentos separados por 1 segundo.
3. **Excepciones no reintentables** (van directo a la DLT): `DeserializationException`, `MethodArgumentNotValidException` (`@Valid @Payload`) y `jakarta.validation.ValidationException`, que incluye `ConstraintViolationException`.
4. **DLT**: el `DeadLetterPublishingRecoverer` publica en `<tópico>.<consumidor>.DLT`, en la **misma partición** del mensaje original. Por ejemplo, el consumidor `report` de `shipments.events` publica en `shipments.events.report.DLT`.
5. **Log**: cada envío a la DLT deja una línea como esta:
   `[KAFKA-DLT] consumidor=report topico=shipments.events particion=1 offset=10 key=7 -> shipments.events.report.DLT | causa: ConstraintViolationException: ...`

Uso previsto:

```java
var cf = KafkaConsumerErrorHandlingTemplate.consumerFactory(bootstrap, "shipments-report",
        ShipmentEvent.class, "cl.duoc.rutaexpress.<servicio>.messaging.kafka.event");
var eh = KafkaConsumerErrorHandlingTemplate.errorHandler(
        KafkaConsumerErrorHandlingTemplate.dltTemplates(bootstrap), "report");
factory.setConsumerFactory(cf);
factory.setCommonErrorHandler(eh);
```

## kafka-admin: consumer groups

| Método | Ruta | Respuesta |
|---|---|---|
| GET | `/consumer-groups` | 200 |
| GET | `/consumer-groups/{id}` (lag) | 200 / 404 |
| DELETE | `/consumer-groups/{id}` | 204; 404 si no existe; **409 si el grupo no está vacío** |
| POST | `/consumer-groups/{id}/reset-offsets` con body `{"topic": "shipments.events", "to": "earliest"}` o `"latest"` | 200 con los offsets nuevos por partición; 404 si no existen el grupo o el tópico; **409 si el grupo no está vacío**; 400 si `to` no es válido |

## Pendiente para la fase 3

Hecho en las fases 3 a 5: la analítica Kafka de notifications se reemplazó por `ms-rutaexpress-audit` y `ms-rutaexpress-report`, y los tópicos y grupos antiguos se eliminaron con la API de kafka-admin.
