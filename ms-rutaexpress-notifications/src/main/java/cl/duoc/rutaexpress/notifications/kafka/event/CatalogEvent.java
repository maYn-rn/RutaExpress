package cl.duoc.rutaexpress.notifications.kafka.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;

/** Datos del servicio del catalogo dentro del envelope (campo "data"). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CatalogEvent(
        Long serviceId,
        String nombre,
        String tipo,
        BigDecimal tarifaBase,
        Integer capacidadTotal,
        Integer capacidadDisponible
) {
}
