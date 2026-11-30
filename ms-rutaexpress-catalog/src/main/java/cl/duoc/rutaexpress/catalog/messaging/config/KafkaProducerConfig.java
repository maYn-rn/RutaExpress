package cl.duoc.rutaexpress.catalog.messaging.config;

import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;

import java.util.HashMap;
import java.util.Map;

/**
 * Productor de Kafka para los eventos del catalogo.
 *
 * - key y value como String: la key es el id del servicio y el value el
 *   EventEnvelope ya serializado a JSON.
 * - acks=all: el broker confirma solo cuando el mensaje esta en todas las
 *   replicas sincronizadas (ISR). Con min.insync.replicas=2 sobrevive a la
 *   caida de un broker sin perder mensajes.
 * - enable.idempotence=true: si el productor reintenta un envio, el broker
 *   descarta el duplicado, asi cada evento queda una sola vez y en orden
 *   dentro de su particion.
 * - max.block.ms=5000: si Kafka no responde, send() se rinde en 5 s en vez
 *   de bloquear la peticion HTTP 60 s (valor por defecto).
 */
@Configuration
public class KafkaProducerConfig {

    @Bean
    public ProducerFactory<String, String> kafkaProducerFactory(
            @Value("${app.kafka.bootstrap-servers}") String bootstrapServers) {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        props.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, 5_000);
        return new DefaultKafkaProducerFactory<>(props);
    }

    @Bean
    public KafkaTemplate<String, String> kafkaTemplate(ProducerFactory<String, String> kafkaProducerFactory) {
        return new KafkaTemplate<>(kafkaProducerFactory);
    }

}
