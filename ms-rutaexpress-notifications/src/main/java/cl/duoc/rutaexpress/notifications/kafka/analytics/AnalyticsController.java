package cl.duoc.rutaexpress.notifications.kafka.analytics;

import cl.duoc.rutaexpress.notifications.kafka.analytics.dto.CatalogSnapshotResponse;
import cl.duoc.rutaexpress.notifications.kafka.analytics.dto.ShipmentEventStatResponse;
import cl.duoc.rutaexpress.notifications.kafka.stats.CatalogSnapshotRepository;
import cl.duoc.rutaexpress.notifications.kafka.stats.ShipmentEventStatRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Vistas de analitica construidas por los consumidores de Kafka.
 *
 * | Metodo | Ruta                     | Accion                                   |
 * |--------|--------------------------|------------------------------------------|
 * | GET    | /api/analytics/shipments | Eventos por estado (mayor cantidad 1ro)  |
 * | GET    | /api/analytics/catalog   | Foto actual del catalogo                 |
 */
@RestController
@RequestMapping("/api/analytics")
@RequiredArgsConstructor
public class AnalyticsController {

    private final ShipmentEventStatRepository shipmentEventStatRepository;
    private final CatalogSnapshotRepository catalogSnapshotRepository;

    @GetMapping("/shipments")
    public List<ShipmentEventStatResponse> shipments() {
        return shipmentEventStatRepository.findAllByOrderByEventCountDesc().stream()
                .map(stat -> new ShipmentEventStatResponse(stat.getStatus(), stat.getEventCount(), stat.getLastEventAt()))
                .toList();
    }

    @GetMapping("/catalog")
    public List<CatalogSnapshotResponse> catalog() {
        return catalogSnapshotRepository.findAll().stream()
                .map(s -> new CatalogSnapshotResponse(s.getServiceId(), s.getNombre(), s.getCapacidadDisponible(),
                        s.getTarifaBase(), s.getLastUpdated()))
                .toList();
    }

}
