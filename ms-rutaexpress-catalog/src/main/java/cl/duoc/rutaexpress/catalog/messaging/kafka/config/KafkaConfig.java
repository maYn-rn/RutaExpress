package cl.duoc.rutaexpress.catalog.messaging.kafka.config;

import cl.duoc.rutaexpress.catalog.messaging.kafka.event.AuditEvent;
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
 * TODA la configuracion Kafka de ms-rutaexpress-catalog: brokers, topico y
 * productor. Ninguna otra clase lee app.kafka.* ni arma propiedades de Kafka.
 *
 * El catalogo solo publica AuditEvent en audit.timeline (key = eventId). Misma
 * configuracion de productor que shipments:
 * - key StringSerializer; value JsonSerializer SIN header __TypeId__ (el
 *   contrato es el JSON); fechas ISO-8601 por el @JsonFormat de los eventos.
 * - acks=all + enable.idempotence=true: confirmado en las replicas sincronizadas
 *   (min.insync.replicas=2) y sin duplicados por reintentos.
 * - retries=5 / retry.backoff.ms=500 / request.timeout.ms=10s /
 *   delivery.timeout.ms=30s; linger.ms=5; max.block.ms=5s para no colgar la
 *   peticion HTTP si Kafka no responde.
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
    public record KafkaTopics(String auditTimeline) {
    }

    @Bean
    public KafkaTopics kafkaTopics(@Value("${app.kafka.topics.audit-timeline}") String auditTimeline) {
        return new KafkaTopics(auditTimeline);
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
     * Serializadores declarados por clase (no instancias) para que Kafka les
     * aplique configure() con estas propiedades y JsonSerializer reciba
     * ADD_TYPE_INFO_HEADERS=false.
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
