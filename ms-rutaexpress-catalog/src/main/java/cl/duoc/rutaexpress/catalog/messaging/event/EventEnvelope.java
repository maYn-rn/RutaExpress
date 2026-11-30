package cl.duoc.rutaexpress.catalog.messaging.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Envelope comun de los eventos del catalogo. Es el mismo formato JSON que usa
 * ms-rutaexpress-shipments (type, eventId, timestamp, traceId, correlationId,
 * data); solo cambia el contenido de "data".
 *
 * - type: hecho de negocio (SERVICE_CREATED, SERVICE_UPDATED, SERVICE_DELETED).
 * - eventId: unico por mensaje; el consumidor lo usa para idempotencia.
 * - timestamp: momento en que se publico (UTC).
 * - traceId: identifica la operacion que genero el evento.
 * - correlationId: agrupa todos los eventos de un mismo servicio ("service-<id>").
 *
 * El contrato con los consumidores es este JSON, no la clase Java.
 */
public record EventEnvelope(
        String type,
        String eventId,
        Instant timestamp,
        String traceId,
        String correlationId,
        CatalogEvent data
) {

    public static final String SERVICE_CREATED = "SERVICE_CREATED";
    public static final String SERVICE_UPDATED = "SERVICE_UPDATED";
    public static final String SERVICE_DELETED = "SERVICE_DELETED";

    public static EventEnvelope of(String type, String traceId, CatalogEvent data) {
        return new EventEnvelope(type, UUID.randomUUID().toString(), Instant.now(), traceId,
                "service-" + data.serviceId(), data);
    }

}
