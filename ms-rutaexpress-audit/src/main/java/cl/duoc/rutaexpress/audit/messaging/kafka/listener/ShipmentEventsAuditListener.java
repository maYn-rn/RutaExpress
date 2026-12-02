package cl.duoc.rutaexpress.audit.messaging.kafka.listener;

import cl.duoc.rutaexpress.audit.messaging.kafka.event.ShipmentEvent;
import cl.duoc.rutaexpress.audit.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * CONSUMIDOR de shipments.events: registra los hechos de negocio de los envios
 * en la auditoria (actor "system"). Solo valida y delega en AuditService.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ShipmentEventsAuditListener {

    private final AuditService auditService;
    private final EventValidator validator;

    @KafkaListener(id = "shipments-events-audit-listener",
            topics = "${app.kafka.topics.shipments-events}",
            groupId = "${app.kafka.consumer.group-id}",
            containerFactory = "shipmentEventContainerFactory")
    public void onShipmentEvent(ConsumerRecord<String, ShipmentEvent> record) {
        ShipmentEvent event = validator.validate(record.value(), record.topic());
        AuditService.Result result = auditService.record(event);
        log.info("[KAFKA-CONSUMER] {} {} | {}-{}@{} key={} eventId={}", event.type(), result,
                record.topic(), record.partition(), record.offset(), record.key(), event.eventId());
    }

}
