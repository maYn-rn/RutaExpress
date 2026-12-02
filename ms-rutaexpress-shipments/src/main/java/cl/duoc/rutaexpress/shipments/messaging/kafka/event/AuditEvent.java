package cl.duoc.rutaexpress.shipments.messaging.kafka.event;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * Evento de auditoria publicado en audit.timeline (key = eventId).
 * Mismo envelope que ShipmentEvent; "data" describe quien hizo que, desde
 * donde y que cambio (AuditEventData).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AuditEvent(
        @NotNull EventType type,
        @NotBlank String eventId,
        @NotNull @JsonFormat(shape = JsonFormat.Shape.STRING) Instant timestamp,
        @NotBlank String traceId,
        @NotBlank String correlationId,
        @NotNull @Valid AuditEventData data
) {
}
