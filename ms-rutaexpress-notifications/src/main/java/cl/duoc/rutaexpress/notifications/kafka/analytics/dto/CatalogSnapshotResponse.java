package cl.duoc.rutaexpress.notifications.kafka.analytics.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record CatalogSnapshotResponse(String serviceId, String nombre, Integer capacidadDisponible,
                                      BigDecimal tarifaBase, Instant lastUpdated) {
}
