package cl.duoc.rutaexpress.audit.messaging.kafka.event;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * Evento de shipments.events (copia local del contrato que publica
 * ms-rutaexpress-shipments; el contrato es el JSON, no la clase).
 *
 * Obligatorios para auditar: type, eventId, timestamp y data. traceId y
 * correlationId son informativos. Campos desconocidos se ignoran para tolerar
 * versiones nuevas del productor.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ShipmentEvent(
        @NotNull(message = "type es obligatorio") EventType type,
        @NotBlank(message = "eventId es obligatorio") String eventId,
        @NotNull(message = "timestamp es obligatorio") @JsonFormat(shape = JsonFormat.Shape.STRING) Instant timestamp,
        String traceId,
        String correlationId,
        @NotNull(message = "data es obligatorio") @Valid ShipmentEventData data
) {
}
