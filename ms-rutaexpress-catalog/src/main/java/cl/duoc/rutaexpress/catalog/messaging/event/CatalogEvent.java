package cl.duoc.rutaexpress.catalog.messaging.event;

import java.math.BigDecimal;

/**
 * Datos del servicio del catalogo que viajan dentro del EventEnvelope (campo
 * "data"). En SERVICE_DELETED llevan el ultimo estado antes de eliminarlo.
 */
public record CatalogEvent(
        Long serviceId,
        String nombre,
        String tipo,
        BigDecimal tarifaBase,
        Integer capacidadTotal,
        Integer capacidadDisponible
) {
}
