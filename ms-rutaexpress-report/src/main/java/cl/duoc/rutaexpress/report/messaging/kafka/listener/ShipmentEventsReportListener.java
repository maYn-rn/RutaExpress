package cl.duoc.rutaexpress.report.messaging.kafka.listener;

import cl.duoc.rutaexpress.report.messaging.kafka.event.ShipmentEvent;
import cl.duoc.rutaexpress.report.service.ReportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * CONSUMIDOR de shipments.events para reportes (group report-service,
 * independiente de audit-service: ambos grupos leen todos los mensajes).
 * Solo valida el DTO y delega en ReportService. Un evento invalido lanza
 * InvalidEventException -> shipments.events.report.DLT sin reintentos.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ShipmentEventsReportListener {

    private final ReportService reportService;
    private final EventValidator validator;

    @KafkaListener(id = "shipments-events-report-listener",
            topics = "${app.kafka.topics.shipments-events}",
            groupId = "${app.kafka.consumer.group-id}",
            containerFactory = "shipmentEventContainerFactory")
    public void onShipmentEvent(ConsumerRecord<String, ShipmentEvent> record) {
        ShipmentEvent event = validator.validate(record.value(), record.topic());
        ReportService.Result result = reportService.apply(event);
        log.info("[KAFKA-CONSUMER] {} {} | {}-{}@{} key={} eventId={}", event.type(), result,
                record.topic(), record.partition(), record.offset(), record.key(), event.eventId());
    }

}
