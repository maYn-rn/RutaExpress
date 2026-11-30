package cl.duoc.rutaexpress.notifications.kafka.service;

import cl.duoc.rutaexpress.notifications.kafka.event.CatalogEvent;
import cl.duoc.rutaexpress.notifications.kafka.event.CatalogEventEnvelope;
import cl.duoc.rutaexpress.notifications.kafka.stats.CatalogSnapshot;
import cl.duoc.rutaexpress.notifications.kafka.stats.CatalogSnapshotRepository;
import cl.duoc.rutaexpress.notifications.messaging.support.InvalidMessageException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Logica de negocio de catalog-events: mantiene catalog_snapshot con la ultima
 * foto de cada servicio. SERVICE_CREATED / SERVICE_UPDATED hacen upsert por
 * serviceId y SERVICE_DELETED elimina la fila.
 *
 * No hay carrera entre hilos: la key del mensaje es el id del servicio, asi
 * que todos los eventos de un servicio caen en la misma particion y los
 * procesa siempre el mismo hilo, en orden.
 */
@Service
@RequiredArgsConstructor
public class CatalogSnapshotService {

    private final CatalogSnapshotRepository repository;

    @Transactional
    public void apply(CatalogEventEnvelope envelope) {
        CatalogEvent data = envelope.data();
        String serviceId = data.serviceId().toString();
        Instant at = envelope.timestamp() != null ? envelope.timestamp() : Instant.now();

        switch (envelope.type()) {
            case CatalogEventEnvelope.SERVICE_CREATED, CatalogEventEnvelope.SERVICE_UPDATED ->
                    repository.save(new CatalogSnapshot(serviceId, data.nombre(), data.capacidadDisponible(),
                            data.tarifaBase(), at));
            case CatalogEventEnvelope.SERVICE_DELETED -> repository.deleteById(serviceId);
            default -> throw new InvalidMessageException("Tipo de evento de catalogo desconocido: " + envelope.type());
        }
    }

}
