package cl.duoc.rutaexpress.audit.messaging.kafka.listener;

import cl.duoc.rutaexpress.audit.messaging.kafka.event.AuditEvent;
import cl.duoc.rutaexpress.audit.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * CONSUMIDOR de audit.timeline. Solo valida el DTO y delega en AuditService;
 * no contiene logica de dominio. Un JSON que no se puede deserializar nunca
 * llega aqui (lo intercepta el ErrorHandlingDeserializer -> DLT); uno que se
 * lee pero es invalido lanza InvalidEventException -> DLT sin reintentos.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuditTimelineListener {

    private final AuditService auditService;
    private final EventValidator validator;

    @KafkaListener(id = "audit-timeline-listener",
            topics = "${app.kafka.topics.audit-timeline}",
            groupId = "${app.kafka.consumer.group-id}",
            containerFactory = "auditEventContainerFactory")
    public void onAuditEvent(ConsumerRecord<String, AuditEvent> record) {
        AuditEvent event = validator.validate(record.value(), record.topic());
        AuditService.Result result = auditService.record(event);
        log.info("[KAFKA-CONSUMER] {} {} | {}-{}@{} key={} eventId={}", event.type(), result,
                record.topic(), record.partition(), record.offset(), record.key(), event.eventId());
    }

}
