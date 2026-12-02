package cl.duoc.rutaexpress.catalog.messaging.kafka.event;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * Copia local del contrato de ms-rutaexpress-shipments. El catalogo no publica
 * este evento; se mantiene para que cada servicio tenga el contrato completo
 * sin depender de una libreria compartida.
 *
 * Evento de negocio de un envio, publicado en el topico shipments.events
 * (key = shipmentId, asi todos los eventos de un envio van a la misma
 * particion y se consumen en orden).
 *
 * Contrato JSON (el contrato es el JSON, no esta clase: cada servicio tiene su copia):
 * <pre>
 * {
 *   "type": "SHIPMENT_STATUS_CHANGED",
 *   "eventId": "uuid",                       // unico por mensaje: idempotencia del consumidor
 *   "timestamp": "2026-12-02T21:31:37.84Z",  // ISO-8601 UTC
 *   "traceId": "uuid",                       // comun a todo lo que genera una misma operacion
 *   "correlationId": "shipment-7",           // agrupa todos los eventos de un envio
 *   "data": { ... ShipmentEventData ... }
 * }
 * </pre>
 * Las validaciones las aplicaran los consumidores (fase 3): un evento invalido
 * no se reintenta, va directo a la DLT.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ShipmentEvent(
        @NotNull EventType type,
        @NotBlank String eventId,
        @NotNull @JsonFormat(shape = JsonFormat.Shape.STRING) Instant timestamp,
        @NotBlank String traceId,
        @NotBlank String correlationId,
        @NotNull @Valid ShipmentEventData data
) {
}
