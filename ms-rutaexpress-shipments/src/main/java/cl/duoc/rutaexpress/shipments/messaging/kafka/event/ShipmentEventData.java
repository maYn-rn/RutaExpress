package cl.duoc.rutaexpress.shipments.messaging.kafka.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

/**
 * Datos del envio dentro de ShipmentEvent ("data"). Son los mismos campos que
 * ya viajaban en el evento anterior (Shipment + estado anterior + motivo).
 *
 * @param shipmentId     id del envio (tambien es la key del mensaje)
 * @param status         estado actual (CREADO, ACEPTADO, EN_TRANSITO, ...)
 * @param previousStatus estado anterior; null en SHIPMENT_CREATED
 * @param origin         ciudad de origen
 * @param destination    ciudad de destino
 * @param weightKg       peso en kg
 * @param customerName   nombre del cliente
 * @param customerEmail  email del cliente (puede ser null en envios antiguos)
 * @param reason         motivo del cambio de estado (ej. entrega FALLIDA); puede ser null
 * @param serviceId      id del servicio del catalogo asociado al envio; null si no tiene
 * @param serviceName    nombre del servicio al crear el envio; null si no tiene
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ShipmentEventData(
        @NotNull Long shipmentId,
        @NotBlank String status,
        String previousStatus,
        String origin,
        String destination,
        @Positive BigDecimal weightKg,
        String customerName,
        String customerEmail,
        String reason,
        Long serviceId,
        String serviceName
) {
}
