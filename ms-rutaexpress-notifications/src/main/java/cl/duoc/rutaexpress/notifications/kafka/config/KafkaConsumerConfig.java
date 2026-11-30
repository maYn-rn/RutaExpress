package cl.duoc.rutaexpress.notifications.kafka.config;

import cl.duoc.rutaexpress.notifications.messaging.support.InvalidMessageException;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.ConsumerAwareRecordRecoverer;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.ListenerExecutionFailedException;
import org.springframework.util.backoff.FixedBackOff;

import java.util.HashMap;
import java.util.Map;

/**
 * Consumidores de Kafka (en paralelo a RabbitMQ, que no se toca).
 *
 * Manejo de errores, equivalente a la DLQ de RabbitMQ:
 *   1er intento falla -> espera 1 s -> 2do intento -> espera 1 s -> 3er intento
 *   si el 3er intento tambien falla, el DeadLetterPublishingRecoverer publica el
 *   mensaje en "<topico>.DLT" (ej. shipment-events.DLT), en la misma particion,
 *   y el consumidor sigue con el siguiente mensaje.
 *
 * Un mensaje mal formado (InvalidMessageException) no se reintenta: va directo
 * al DLT, igual que en RabbitMQ.
 */
@Slf4j
@Configuration
public class KafkaConsumerConfig {

    /** FixedBackOff cuenta REintentos: 2 reintentos + el intento original = 3 intentos. */
    private static final long RETRY_INTERVAL_MS = 1_000L;
    private static final long MAX_RETRIES = 2L;

    private final String bootstrapServers;

    public KafkaConsumerConfig(@Value("${app.kafka.bootstrap-servers}") String bootstrapServers) {
        this.bootstrapServers = bootstrapServers;
    }

    @Bean
    public ConsumerFactory<String, String> kafkaConsumerFactory() {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        // Un grupo nuevo empieza desde el primer mensaje disponible del topico
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        return new DefaultKafkaConsumerFactory<>(props);
    }

    /** Productor usado solo para publicar en los topicos .DLT. */
    @Bean
    public ProducerFactory<String, String> kafkaProducerFactory() {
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

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        DeadLetterPublishingRecoverer deadLetterRecoverer = new DeadLetterPublishingRecoverer(kafkaTemplate);
        // Se envuelve el DLPR para dejar un log ERROR con el contexto del mensaje antes
        // de reenviarlo al DLT. Se usa ConsumerAwareRecordRecoverer para seguir pasandole
        // el Consumer al DLPR (lo usa, por ejemplo, para el header del consumer group original).
        ConsumerAwareRecordRecoverer recoverer = (record, consumer, ex) -> {
            Throwable cause = rootCause(ex);
            log.error("[KAFKA-DLT] Enviando a {}.DLT | topic={} particion={} offset={} key={} | {}: {}",
                    record.topic(), record.topic(), record.partition(), record.offset(), record.key(),
                    cause.getClass().getName(), cause.getMessage());
            deadLetterRecoverer.accept(record, consumer, ex);
        };
        DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer,
                new FixedBackOff(RETRY_INTERVAL_MS, MAX_RETRIES));
        errorHandler.addNotRetryableExceptions(InvalidMessageException.class);
        errorHandler.setRetryListeners((record, ex, deliveryAttempt) ->
                log.warn("[KAFKA] Intento {} fallido | {}-{}@{} | {}", deliveryAttempt, record.topic(),
                        record.partition(), record.offset(), ex.getMessage()));
        return errorHandler;
    }

    /**
     * Nombre "kafkaListenerContainerFactory": es el que usan los @KafkaListener por defecto.
     *
     * Concurrencia: cada @KafkaListener levanta {@code concurrency} hilos consumidores,
     * todos con el mismo group.id. Kafka reparte las particiones del topico entre los
     * miembros del consumer group (cada particion la lee un solo miembro a la vez):
     * con 3 particiones y concurrency=3, cada hilo queda con 1 particion. Si se
     * levantan mas instancias del servicio, el grupo se rebalancea y las particiones
     * se redistribuyen; los miembros que sobren (mas que particiones) quedan ociosos.
     * El orden se mantiene por key, porque una key siempre va a la misma particion.
     */
    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, String> kafkaListenerContainerFactory(
            ConsumerFactory<String, String> kafkaConsumerFactory, DefaultErrorHandler kafkaErrorHandler,
            @Value("${app.kafka.consumer.concurrency:3}") int concurrency) {
        ConcurrentKafkaListenerContainerFactory<String, String> factory = new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(kafkaConsumerFactory);
        factory.setCommonErrorHandler(kafkaErrorHandler);
        factory.setConcurrency(concurrency);
        return factory;
    }

    /** El listener envuelve la excepcion real en ListenerExecutionFailedException: se desenvuelve para el log. */
    private static Throwable rootCause(Throwable ex) {
        Throwable current = ex;
        while (current instanceof ListenerExecutionFailedException && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

}
