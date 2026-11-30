package cl.duoc.rutaexpress.notifications.kafka.listener;

import cl.duoc.rutaexpress.notifications.kafka.service.ShipmentAnalyticsService;
import cl.duoc.rutaexpress.notifications.messaging.event.EventEnvelope;
import cl.duoc.rutaexpress.notifications.messaging.support.InvalidMessageException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * CONSUMIDOR KAFKA de shipment-events: solo deserializa y valida el JSON y
 * delega en ShipmentAnalyticsService (la logica de negocio vive alli).
 *
 * Reusa el EventEnvelope de messaging.event: es el mismo JSON que viaja por
 * RabbitMQ. Si el procesamiento falla 3 veces, el mensaje va a shipment-events.DLT.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ShipmentEventsListener {

    private final ShipmentAnalyticsService analyticsService;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "${app.kafka.topics.shipment-events}",
            groupId = "${app.kafka.consumer-groups.shipment-analytics}")
    public void onShipmentEvent(ConsumerRecord<String, String> record) {
        EventEnvelope envelope = parse(record.value());
        long total = analyticsService.registerEvent(envelope);

        log.info("[KAFKA-CONSUMER] {} | envio id={} | estado={} -> total={} | {}-{}@{} | eventId={}",
                envelope.type(), record.key(), envelope.data().estado(), total,
                record.topic(), record.partition(), record.offset(), envelope.eventId());
    }

    private EventEnvelope parse(String json) {
        EventEnvelope envelope;
        try {
            envelope = objectMapper.readValue(json, EventEnvelope.class);
        } catch (JsonProcessingException ex) {
            throw new InvalidMessageException("JSON invalido en shipment-events: " + ex.getOriginalMessage(), ex);
        }
        if (envelope.data() == null || envelope.data().estado() == null || envelope.data().estado().isBlank()) {
            throw new InvalidMessageException("El evento " + envelope.eventId() + " no trae data.estado");
        }
        return envelope;
    }

}
