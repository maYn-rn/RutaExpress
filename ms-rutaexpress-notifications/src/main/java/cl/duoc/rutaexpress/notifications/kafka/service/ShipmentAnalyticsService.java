package cl.duoc.rutaexpress.notifications.kafka.service;

import cl.duoc.rutaexpress.notifications.kafka.stats.ShipmentEventStat;
import cl.duoc.rutaexpress.notifications.kafka.stats.ShipmentEventStatRepository;
import cl.duoc.rutaexpress.notifications.messaging.event.EventEnvelope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Logica de negocio de shipment-events: cuenta cuantos eventos llegan por cada
 * estado del envio (una fila por estado en shipment_event_stat).
 *
 * Con concurrency=3 hay hasta 3 hilos procesando particiones distintas, y dos
 * de ellos pueden traer el mismo estado a la vez. Por eso el conteo es un
 * UPDATE atomico; si la fila aun no existe se inserta. Si dos hilos insertan
 * el mismo estado al mismo tiempo, el UNIQUE(status) rechaza al segundo, el
 * DefaultErrorHandler reintenta y en ese reintento ya entra por el UPDATE.
 */
@Service
@RequiredArgsConstructor
public class ShipmentAnalyticsService {

    private final ShipmentEventStatRepository repository;

    /** @return el total acumulado para el estado del evento, tras registrarlo */
    @Transactional
    public long registerEvent(EventEnvelope envelope) {
        String status = envelope.data().estado();
        Instant at = envelope.timestamp() != null ? envelope.timestamp() : Instant.now();

        if (repository.incrementCount(status, at) == 0) {
            repository.saveAndFlush(ShipmentEventStat.first(status, at));
        }
        return repository.findByStatus(status).map(ShipmentEventStat::getEventCount).orElse(0L);
    }

}
