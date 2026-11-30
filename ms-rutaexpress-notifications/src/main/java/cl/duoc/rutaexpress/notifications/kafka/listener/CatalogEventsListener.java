package cl.duoc.rutaexpress.notifications.kafka.listener;

import cl.duoc.rutaexpress.notifications.kafka.event.CatalogEventEnvelope;
import cl.duoc.rutaexpress.notifications.kafka.service.CatalogSnapshotService;
import cl.duoc.rutaexpress.notifications.messaging.support.InvalidMessageException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * CONSUMIDOR KAFKA de catalog-events: solo deserializa y valida el JSON y
 * delega en CatalogSnapshotService (la logica de negocio vive alli).
 *
 * Si el procesamiento falla 3 veces, el mensaje va a catalog-events.DLT.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CatalogEventsListener {

    private final CatalogSnapshotService snapshotService;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "${app.kafka.topics.catalog-events}",
            groupId = "${app.kafka.consumer-groups.catalog-analytics}")
    public void onCatalogEvent(ConsumerRecord<String, String> record) {
        CatalogEventEnvelope envelope = parse(record.value());
        snapshotService.apply(envelope);

        log.info("[KAFKA-CONSUMER] {} | servicio id={} | {}-{}@{} | eventId={}",
                envelope.type(), envelope.data().serviceId(), record.topic(), record.partition(),
                record.offset(), envelope.eventId());
    }

    private CatalogEventEnvelope parse(String json) {
        CatalogEventEnvelope envelope;
        try {
            envelope = objectMapper.readValue(json, CatalogEventEnvelope.class);
        } catch (JsonProcessingException ex) {
            throw new InvalidMessageException("JSON invalido en catalog-events: " + ex.getOriginalMessage(), ex);
        }
        if (envelope.type() == null || envelope.data() == null || envelope.data().serviceId() == null) {
            throw new InvalidMessageException("El evento " + envelope.eventId() + " no trae type o data.serviceId");
        }
        return envelope;
    }

}
