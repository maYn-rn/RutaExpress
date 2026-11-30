package cl.duoc.rutaexpress.catalog.messaging.producer;

import cl.duoc.rutaexpress.catalog.entity.Service;
import cl.duoc.rutaexpress.catalog.messaging.event.CatalogEvent;
import cl.duoc.rutaexpress.catalog.messaging.event.EventEnvelope;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * PRODUCTOR KAFKA: publica los cambios del catalogo en el topico
 * catalog-events, con el mismo EventEnvelope que usa shipments.
 *
 * La key del mensaje es siempre el id del servicio: Kafka manda todos los
 * eventos de un mismo servicio a la misma particion, asi que se consumen en
 * orden (creado -> actualizado -> eliminado).
 *
 * send() es asincrono: los errores inmediatos (ej. Kafka no responde en
 * max.block.ms) se lanzan al llamador, y los rechazos del broker llegan
 * despues y solo se registran en el log.
 */
@Slf4j
@Component
public class CatalogEventPublisher {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final String topic;

    public CatalogEventPublisher(KafkaTemplate<String, String> kafkaTemplate,
                                 ObjectMapper objectMapper,
                                 @Value("${app.kafka.topics.catalog-events}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.topic = topic;
    }

    public void publish(Service service, String eventType) {
        EventEnvelope envelope = EventEnvelope.of(eventType, UUID.randomUUID().toString(), toEvent(service));
        String key = service.getId().toString();
        String payload = toJson(envelope);

        kafkaTemplate.send(topic, key, payload).whenComplete((result, ex) -> {
            if (ex != null) {
                log.error("[KAFKA] No se pudo publicar {} del servicio id={} en {}: {}",
                        envelope.type(), key, topic, ex.getMessage());
            } else {
                log.info("[KAFKA] {} publicado | servicio id={} | {}-{}@{} | eventId={} | traceId={}",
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

    private CatalogEvent toEvent(Service service) {
        return new CatalogEvent(
                service.getId(),
                service.getNombre(),
                service.getTipo(),
                service.getTarifaBase(),
                service.getCapacidadTotal(),
                service.getCapacidadDisponible()
        );
    }

}
