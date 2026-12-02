# Fase 4: ms-rutaexpress-report y retiro de Kafka en notifications

## ms-rutaexpress-report (puerto 8088)

`ms-rutaexpress-report` consume `shipments.events` con su propio grupo, `report-service`, independiente de `audit-service`, y mantiene una fila por envío en `shipment_fact` (esquema `rutaexpress_report`).

- **Idempotencia**: la tabla `processed_event` (cuya clave primaria es `eventId`) se escribe en la misma transacción que el cambio en `shipment_fact`.
- **Eventos fuera de orden**:
  - Si un cambio de estado llega antes que la creación, se crea la fila igual.
  - `currentStatus` solo cambia si el timestamp del evento es mayor o igual a `lastStatusAt`.
  - El lead time se recalcula con cada evento.
- **Errores**: un mensaje inválido se manda directo, sin reintentos, a `shipments.events.report.DLT`, en la misma partición del original. Los errores transitorios se reintentan 2 veces antes (`FixedBackOff(1000, 2)`).

| Endpoint | Descripción |
|---|---|
| `GET /api/report/kpis?range=last24h\|last7d\|last30d` | `shipmentsPerHour` cubre todas las horas de la ventana; las que no tienen envíos van en 0. `averageLeadTimeSeconds` promedia los envíos entregados en la ventana y es null si no hay ninguno. `activeByStatus` es una foto del momento actual con los estados no finales. `totalShipments` cuenta los envíos creados en la ventana. |
| `GET /api/report/top-services?range=last7d&limit=5` | Servicios más usados, agrupados por `serviceId`. Los envíos sin servicio no cuentan. |

Un rango inválido responde 400. Cualquier escritura (POST, PUT, DELETE) responde 405.

Estados de un envío: CREADO, ACEPTADO, EN_TRANSITO y FALLIDO son **activos** (FALLIDO admite reintento); ENTREGADO y CANCELADO son **finales**.

## Servicio asociado al envío

- `Shipment`, `ShipmentRequestDTO`, `ShipmentResponseDTO` y `ShipmentEventData` tienen ahora `serviceId` y `serviceName`, ambos **opcionales**. Las columnas `service_id` y `service_name` las agregó `ddl-auto=update`, sin tocar los datos existentes.
- El nombre del servicio **viaja en el evento**, así que report no consulta catalog. Si después el servicio se renombra o se elimina, el envío conserva el nombre con el que se creó.
- Report toma `serviceId` y `serviceName` del evento `SHIPMENT_CREATED`.
- Los envíos creados antes de este cambio quedan con null y se excluyen del ranking.

## Pendiente para la fase 5

- **Frontend**: el formulario de crear envío debe tener un **selector de servicios**. Las opciones se cargan desde `GET /api/catalog/services` (a través del BFF) y el formulario envía `serviceId` y `serviceName` junto con el resto del envío. El BFF ya reenvía el body tal cual, así que no necesita cambios para esto.
- **BFF**: `AnalyticsProxyController` (`/api/analytics/shipments` y `/api/analytics/catalog`) apunta a endpoints de notifications que ya no existen. Hay que retirarlo o reemplazarlo por un proxy a report (`/api/report/*`) y a audit (`/api/audit/*`) con los roles que correspondan.
- **Kafka**: los consumer groups y tópicos de la antigua analítica de notifications quedaron vacíos; se eliminan con la API de kafka-admin (hecho en la fase 5).
