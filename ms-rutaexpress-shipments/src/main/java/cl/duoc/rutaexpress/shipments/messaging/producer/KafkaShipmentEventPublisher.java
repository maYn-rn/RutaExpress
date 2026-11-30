package cl.duoc.rutaexpress.shipments.messaging.producer;

import cl.duoc.rutaexpress.shipments.entity.Shipment;
import cl.duoc.rutaexpress.shipments.entity.ShipmentStatus;
import cl.duoc.rutaexpress.shipments.messaging.event.EventEnvelope;
import cl.duoc.rutaexpress.shipments.messaging.event.ShipmentEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * PRODUCTOR KAFKA: publica los eventos de envio en el topico shipment-events,
 * en paralelo a RabbitMQ y con el mismo EventEnvelope (mismo JSON, mismo
 * ObjectMapper de Spring).
 *
 * La key del mensaje es siempre el id del envio: Kafka manda todos los eventos
 * de un mismo envio a la misma particion, asi que se consumen en orden.
 *
 * send() es asincrono: los errores inmediatos (ej. Kafka no responde en
 * max.block.ms) se lanzan al llamador, y los rechazos del broker llegan
 * despues y solo se registran en el log.
 */
@Slf4j
@Component
public class KafkaShipmentEventPublisher {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final String topic;

    public KafkaShipmentEventPublisher(KafkaTemplate<String, String> kafkaTemplate,
                                       ObjectMapper objectMapper,
                                       @Value("${app.kafka.topics.shipment-events}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.topic = topic;
    }

    public void publish(Shipment shipment, String eventType) {
        publish(shipment, eventType, null, null);
    }

    /** Para cambios de estado: incluye estadoAnterior y motivo, igual que el mensaje de RabbitMQ. */
    public void publish(Shipment shipment, String eventType, ShipmentStatus previousStatus, String motivo) {
        EventEnvelope envelope = EventEnvelope.of(eventType, UUID.randomUUID().toString(),
                toEvent(shipment, previousStatus, motivo));
        String key = shipment.getId().toString();
        String payload = toJson(envelope);

        kafkaTemplate.send(topic, key, payload).whenComplete((result, ex) -> {
            if (ex != null) {
                log.error("[KAFKA] No se pudo publicar {} del envio id={} en {}: {}",
                        envelope.type(), key, topic, ex.getMessage());
            } else {
                log.info("[KAFKA] {} publicado | envio id={} | {}-{}@{} | eventId={} | traceId={}",
                        envelope.type(), key, topic, result.getRecordMetadata().partition(),
                        result.getRecordMetadata().offset(), envelope.eventId(), envelope.traceId());
            }
        });
    }

    private String toJson(EventEnvelope envelope) {
        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("No se pudo serializar el evento " + envelope.type(), ex);
        }
    }

    private ShipmentEvent toEvent(Shipment shipment, ShipmentStatus previousStatus, String motivo) {
        return new ShipmentEvent(
                shipment.getId(),
                shipment.getOrigen(),
                shipment.getDestino(),
                shipment.getPesoKg(),
                shipment.getClienteNombre(),
                shipment.getClienteEmail(),
                previousStatus != null ? previousStatus.name() : null,
                shipment.getEstado().name(),
                motivo
        );
    }

}
