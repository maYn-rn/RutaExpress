package cl.duoc.rutaexpress.report.service;

import cl.duoc.rutaexpress.report.entity.ProcessedEvent;
import cl.duoc.rutaexpress.report.entity.ShipmentFact;
import cl.duoc.rutaexpress.report.entity.ShipmentStatuses;
import cl.duoc.rutaexpress.report.messaging.kafka.event.EventType;
import cl.duoc.rutaexpress.report.messaging.kafka.event.ShipmentEvent;
import cl.duoc.rutaexpress.report.messaging.kafka.event.ShipmentEventData;
import cl.duoc.rutaexpress.report.repository.ProcessedEventRepository;
import cl.duoc.rutaexpress.report.repository.ShipmentFactRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * Aplica los eventos de shipments.events a ShipmentFact. No sabe nada de Kafka.
 *
 * - Idempotente: cada eventId se aplica una sola vez (tabla processed_event, en
 *   la misma transaccion que el cambio del hecho).
 * - Tolera eventos fuera de orden:
 *     - si llega un cambio de estado antes que la creacion, se crea la fila
 *       sin createdAt y se completa cuando llegue SHIPMENT_CREATED;
 *     - currentStatus solo cambia si el evento es igual o mas reciente que
 *       lastStatusAt (un evento viejo no pisa un estado nuevo);
 *     - deliveredAt y createdAt se fijan aunque lleguen tarde, y el lead time
 *       se recalcula en cada evento.
 * - serviceId / serviceName se toman de SHIPMENT_CREATED (vienen en el evento).
 * Normalmente no hay desorden (key = shipmentId -> misma particion), pero si
 * puede haberlo al reprocesar (reset de offsets) o al reinyectar desde la DLT.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportService {

    private final ShipmentFactRepository factRepository;
    private final ProcessedEventRepository processedEventRepository;
    private final Clock clock;

    public enum Result { APPLIED, DUPLICATE }

    @Transactional
    public Result apply(ShipmentEvent event) {
        if (processedEventRepository.existsById(event.eventId())) {
            log.info("[REPORT] Evento duplicado ignorado | eventId={} type={} envio id={}",
                    event.eventId(), event.type(), event.data().shipmentId());
            return Result.DUPLICATE;
        }
        ShipmentEventData data = event.data();
        Instant at = event.timestamp();
        ShipmentFact fact = factRepository.findById(data.shipmentId())
                .orElseGet(() -> ShipmentFact.builder().shipmentId(data.shipmentId()).build());

        if (event.type() == EventType.SHIPMENT_CREATED) {
            if (fact.getCreatedAt() == null || at.isBefore(fact.getCreatedAt())) {
                fact.setCreatedAt(at);
            }
            // El servicio se elige al crear el envio y viaja en el evento (id + nombre):
            // report no consulta catalog. null = envio sin servicio (queda fuera del ranking).
            fact.setServiceId(data.serviceId());
            fact.setServiceName(data.serviceName());
        }
        if (fact.getLastStatusAt() == null || !at.isBefore(fact.getLastStatusAt())) {
            fact.setCurrentStatus(data.status());
            fact.setLastStatusAt(at);
        } else {
            log.info("[REPORT] Evento fuera de orden: {} ({}) es anterior al estado actual {} ({}); no cambia el estado",
                    data.status(), at, fact.getCurrentStatus(), fact.getLastStatusAt());
        }
        if (ShipmentStatuses.DELIVERED.equals(data.status())
                && (fact.getDeliveredAt() == null || at.isBefore(fact.getDeliveredAt()))) {
            fact.setDeliveredAt(at);
        }
        fact.recomputeLeadTime();

        factRepository.save(fact);
        processedEventRepository.save(new ProcessedEvent(event.eventId(), Instant.now(clock)));
        log.info("[REPORT] {} aplicado | envio id={} estado={} leadTime={}s | eventId={}", event.type(),
                fact.getShipmentId(), fact.getCurrentStatus(), fact.getLeadTimeSeconds(), event.eventId());
        return Result.APPLIED;
    }

}
