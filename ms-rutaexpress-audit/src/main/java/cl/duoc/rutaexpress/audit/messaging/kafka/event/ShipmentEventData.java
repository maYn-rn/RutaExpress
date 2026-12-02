package cl.duoc.rutaexpress.audit.messaging.kafka.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/** "data" de ShipmentEvent. shipmentId y status son necesarios para la linea de tiempo. */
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
