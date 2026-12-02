package cl.duoc.rutaexpress.audit.messaging.kafka.event;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * Evento de audit.timeline (copia local del contrato que publican shipments y
 * catalog). Obligatorios: type, eventId, timestamp y data.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AuditEvent(
        @NotNull(message = "type es obligatorio") EventType type,
        @NotBlank(message = "eventId es obligatorio") String eventId,
        @NotNull(message = "timestamp es obligatorio") @JsonFormat(shape = JsonFormat.Shape.STRING) Instant timestamp,
        String traceId,
        String correlationId,
        @NotNull(message = "data es obligatorio") @Valid AuditEventData data
) {
}
