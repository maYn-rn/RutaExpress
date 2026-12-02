package cl.duoc.rutaexpress.report.messaging.kafka.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * "data" de ShipmentEvent. Para los reportes se necesitan shipmentId y status;
 * serviceId es opcional (envios sin servicio del catalogo).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ShipmentEventData(
        @NotNull(message = "data.shipmentId es obligatorio") Long shipmentId,
        @NotBlank(message = "data.status es obligatorio") String status,
        String previousStatus,
        String origin,
        String destination,
        BigDecimal weightKg,
        String customerName,
        String customerEmail,
        String reason,
        Long serviceId,
        String serviceName
) {
}
