package cl.duoc.rutaexpress.notifications.kafka.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;

/**
 * Envelope publicado por ms-rutaexpress-catalog en catalog-events. Mismo
 * formato JSON que el EventEnvelope de messaging.event (type, eventId,
 * timestamp, traceId, correlationId, data); se copia aparte solo porque alli
 * "data" esta tipado como ShipmentEvent.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CatalogEventEnvelope(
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

}
