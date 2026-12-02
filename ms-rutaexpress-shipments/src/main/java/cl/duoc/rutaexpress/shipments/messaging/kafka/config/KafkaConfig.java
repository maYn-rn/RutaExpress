package cl.duoc.rutaexpress.shipments.messaging.kafka.config;

import cl.duoc.rutaexpress.shipments.messaging.kafka.event.AuditEvent;
import cl.duoc.rutaexpress.shipments.messaging.kafka.event.ShipmentEvent;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.serializer.JsonSerializer;

import java.util.HashMap;
import java.util.Map;

/**
 * TODA la configuracion Kafka de ms-rutaexpress-shipments: brokers, topicos y
 * productores. Ninguna otra clase lee app.kafka.* ni arma propiedades de Kafka.
 *
 * Productores (uno por tipo de evento, ambos con la misma configuracion):
 * - key: StringSerializer (shipmentId en shipments.events, eventId en audit.timeline).
 * - value: JsonSerializer SIN headers de tipo (__TypeId__): el contrato es el
 *   JSON, no la clase Java, asi el consumidor no necesita conocer el paquete del
 *   productor. Las fechas salen en ISO-8601 por el @JsonFormat de los eventos.
 * - acks=all + enable.idempotence=true: el broker confirma cuando el mensaje
 *   esta en todas las replicas sincronizadas (min.insync.replicas=2) y descarta
 *   duplicados de los reintentos -> sin perdidas ni duplicados por particion.
 * - retries=5 / retry.backoff.ms=500 / request.timeout.ms=10s /
 *   delivery.timeout.ms=30s: cubre la caida y re-eleccion de lider de un
 *   broker; pasado ese plazo el envio falla y queda en el log.
 * - linger.ms=5: agrupa en lotes los mensajes que llegan casi juntos (ej. el
 *   ShipmentEvent y el AuditEvent de una misma operacion) con 5 ms de espera maxima.
 * - max.block.ms=5s: si Kafka no responde, send() se rinde en 5 s en vez de
 *   bloquear la peticion HTTP 60 s (valor por defecto).
 */
@Configuration
public class KafkaConfig {

    static final int RETRIES = 5;
    static final int RETRY_BACKOFF_MS = 500;
    static final int REQUEST_TIMEOUT_MS = 10_000;
    static final int DELIVERY_TIMEOUT_MS = 30_000;
    static final int LINGER_MS = 5;
    static final int MAX_BLOCK_MS = 5_000;

    /** Nombres de los topicos donde publica este servicio. */
    public record KafkaTopics(String shipmentsEvents, String auditTimeline) {
    }

    @Bean
    public KafkaTopics kafkaTopics(@Value("${app.kafka.topics.shipments-events}") String shipmentsEvents,
                                   @Value("${app.kafka.topics.audit-timeline}") String auditTimeline) {
        return new KafkaTopics(shipmentsEvents, auditTimeline);
    }

    @Bean
    public ProducerFactory<String, ShipmentEvent> shipmentEventProducerFactory(
            @Value("${app.kafka.bootstrap-servers}") String bootstrapServers) {
        return new DefaultKafkaProducerFactory<>(producerProps(bootstrapServers));
    }

    @Bean
    public KafkaTemplate<String, ShipmentEvent> shipmentEventKafkaTemplate(
            ProducerFactory<String, ShipmentEvent> shipmentEventProducerFactory) {
        return new KafkaTemplate<>(shipmentEventProducerFactory);
    }

    @Bean
    public ProducerFactory<String, AuditEvent> auditEventProducerFactory(
            @Value("${app.kafka.bootstrap-servers}") String bootstrapServers) {
        return new DefaultKafkaProducerFactory<>(producerProps(bootstrapServers));
    }

    @Bean
    public KafkaTemplate<String, AuditEvent> auditEventKafkaTemplate(
            ProducerFactory<String, AuditEvent> auditEventProducerFactory) {
        return new KafkaTemplate<>(auditEventProducerFactory);
    }

    /**
     * Los serializadores se declaran por clase (no como instancias) para que
     * Kafka les aplique configure() con estas mismas propiedades: asi
     * JsonSerializer recibe ADD_TYPE_INFO_HEADERS=false. Si se pasara una
     * instancia ya creada, esa propiedad no se aplicaria y se enviaria el
     * header __TypeId__ (lo detecta KafkaEventSerializationTest).
     */
    static Map<String, Object> producerProps(String bootstrapServers) {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);
        props.put(JsonSerializer.ADD_TYPE_INFO_HEADERS, false);
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        props.put(ProducerConfig.RETRIES_CONFIG, RETRIES);
        props.put(ProducerConfig.RETRY_BACKOFF_MS_CONFIG, RETRY_BACKOFF_MS);
        props.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, REQUEST_TIMEOUT_MS);
        props.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, DELIVERY_TIMEOUT_MS);
        props.put(ProducerConfig.LINGER_MS_CONFIG, LINGER_MS);
        props.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, MAX_BLOCK_MS);
        return props;
    }

}
