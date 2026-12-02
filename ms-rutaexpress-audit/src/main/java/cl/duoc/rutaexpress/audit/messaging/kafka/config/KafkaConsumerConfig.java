package cl.duoc.rutaexpress.audit.messaging.kafka.config;

import cl.duoc.rutaexpress.audit.messaging.kafka.event.AuditEvent;
import cl.duoc.rutaexpress.audit.messaging.kafka.event.ShipmentEvent;
import cl.duoc.rutaexpress.audit.messaging.kafka.listener.InvalidEventException;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ConsumerAwareRecordRecoverer;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.util.backoff.FixedBackOff;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * TODA la configuracion Kafka de ms-rutaexpress-audit (consumidores + DLT).
 *
 * Consumidores (dos factories tipadas, una por topico):
 * - value: ErrorHandlingDeserializer envolviendo JsonDeserializer con
 *   VALUE_DEFAULT_TYPE = DTO local y USE_TYPE_INFO_HEADERS=false (los
 *   productores no envian __TypeId__). Campos desconocidos se ignoran
 *   (@JsonIgnoreProperties en los DTO). Un JSON roto no tumba el consumidor:
 *   llega al error handler como DeserializationException.
 * - group.id audit-service para ambos listeners (app.kafka.consumer.group-id).
 * - auto.offset.reset=earliest: un grupo nuevo audita desde el inicio retenido.
 * - enable.auto.commit=false + AckMode RECORD: el offset se confirma despues
 *   de procesar CADA registro (si el servicio cae, a lo sumo se reprocesa uno,
 *   y la idempotencia por (source, eventId) evita duplicarlo).
 * - concurrency (app.kafka.consumer.concurrency, por defecto 3): un hilo por
 *   particion; 2 listeners x 3 = 6 miembros en el grupo.
 *
 * Errores:
 * - DefaultErrorHandler con FixedBackOff(1000, 2): 1 intento + 2 reintentos.
 * - No reintentables (directo a la DLT): InvalidEventException (validacion) y
 *   DeserializationException (por defecto en Spring Kafka).
 * - DeadLetterPublishingRecoverer -> <topico>.audit.DLT en la MISMA particion,
 *   con los headers de error estandar (kafka_dlt-exception-fqcn,
 *   -message, -stacktrace, -original-topic/partition/offset...).
 *   Dos plantillas: byte[] para los mensajes que no se pudieron deserializar
 *   (se publican sus bytes originales) y JSON para los demas.
 * - Log [KAFKA-DLT] con topico, particion, offset, key, destino y causa.
 */
@Slf4j
@Configuration
public class KafkaConsumerConfig {

    /** FixedBackOff cuenta REintentos: 2 reintentos + el intento original = 3 intentos. */
    public static final long RETRY_INTERVAL_MS = 1_000L;
    public static final long MAX_RETRIES = 2L;

    private final String bootstrapServers;
    private final int concurrency;
    private final String dltName;
    private final boolean autoStartup;

    public KafkaConsumerConfig(@Value("${app.kafka.bootstrap-servers}") String bootstrapServers,
                               @Value("${app.kafka.consumer.concurrency:3}") int concurrency,
                               @Value("${app.kafka.consumer.dlt-name}") String dltName,
                               @Value("${app.kafka.consumer.auto-startup:true}") boolean autoStartup) {
        this.bootstrapServers = bootstrapServers;
        this.concurrency = concurrency;
        this.dltName = dltName;
        this.autoStartup = autoStartup;
    }

    // ------------------------------------------------------------ consumidores

    @Bean
    public ConsumerFactory<String, AuditEvent> auditEventConsumerFactory() {
        return new DefaultKafkaConsumerFactory<>(consumerProps(bootstrapServers, AuditEvent.class));
    }

    @Bean
    public ConsumerFactory<String, ShipmentEvent> shipmentEventConsumerFactory() {
        return new DefaultKafkaConsumerFactory<>(consumerProps(bootstrapServers, ShipmentEvent.class));
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, AuditEvent> auditEventContainerFactory(
            ConsumerFactory<String, AuditEvent> auditEventConsumerFactory, DefaultErrorHandler auditErrorHandler) {
        return containerFactory(auditEventConsumerFactory, auditErrorHandler);
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, ShipmentEvent> shipmentEventContainerFactory(
            ConsumerFactory<String, ShipmentEvent> shipmentEventConsumerFactory, DefaultErrorHandler auditErrorHandler) {
        return containerFactory(shipmentEventConsumerFactory, auditErrorHandler);
    }

    private <T> ConcurrentKafkaListenerContainerFactory<String, T> containerFactory(
            ConsumerFactory<String, T> consumerFactory, DefaultErrorHandler errorHandler) {
        ConcurrentKafkaListenerContainerFactory<String, T> factory = new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory);
        factory.setCommonErrorHandler(errorHandler);
        factory.setConcurrency(concurrency);
        factory.setAutoStartup(autoStartup);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
        return factory;
    }

    /** El group.id lo fija cada @KafkaListener (app.kafka.consumer.group-id). */
    public static Map<String, Object> consumerProps(String bootstrapServers, Class<?> valueType) {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class);
        props.put(ErrorHandlingDeserializer.VALUE_DESERIALIZER_CLASS, JsonDeserializer.class);
        props.put(JsonDeserializer.VALUE_DEFAULT_TYPE, valueType.getName());
        props.put(JsonDeserializer.USE_TYPE_INFO_HEADERS, false);
        props.put(JsonDeserializer.TRUSTED_PACKAGES, valueType.getPackageName());
        return props;
    }

    // --------------------------------------------------------------------- DLT

    /** Bytes originales de los mensajes que no se pudieron deserializar. */
    @Bean
    public KafkaTemplate<String, byte[]> dltBytesTemplate() {
        return new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(dltProducerProps(),
                new StringSerializer(), new ByteArraySerializer()));
    }

    /** Eventos que se leyeron pero fallaron (validacion, BD...), re-publicados como JSON. */
    @Bean
    public KafkaTemplate<String, Object> dltJsonTemplate() {
        // Instancia ya creada: el "sin __TypeId__" se fija con el setter (no recibe configure(props))
        JsonSerializer<Object> json = new JsonSerializer<>();
        json.setAddTypeInfo(false);
        return new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(dltProducerProps(), new StringSerializer(), json));
    }

    @Bean
    public DefaultErrorHandler auditErrorHandler(KafkaTemplate<String, byte[]> dltBytesTemplate,
                                                 KafkaTemplate<String, Object> dltJsonTemplate) {
        // El orden importa: byte[] tambien es un Object
        Map<Class<?>, KafkaOperations<?, ?>> templates = new LinkedHashMap<>();
        templates.put(byte[].class, dltBytesTemplate);
        templates.put(Object.class, dltJsonTemplate);
        return errorHandler(new DeadLetterPublishingRecoverer(templates, dltDestination(dltName)), dltName);
    }

    /** &lt;topico&gt;.&lt;dltName&gt;.DLT en la misma particion del mensaje original. */
    public static BiFunction<ConsumerRecord<?, ?>, Exception, TopicPartition> dltDestination(String dltName) {
        return (record, ex) -> new TopicPartition(dltTopic(record.topic(), dltName), record.partition());
    }

    public static String dltTopic(String topic, String dltName) {
        return topic + "." + dltName + ".DLT";
    }

    /** Publico y estatico para probar la politica sin levantar Spring ni Kafka. */
    public static DefaultErrorHandler errorHandler(DeadLetterPublishingRecoverer dlt, String dltName) {
        ConsumerAwareRecordRecoverer recoverer = (record, consumer, ex) -> {
            Throwable cause = NestedExceptionUtils.getMostSpecificCause(ex);
            log.error("[KAFKA-DLT] topico={} particion={} offset={} key={} -> {} | causa: {}: {}",
                    record.topic(), record.partition(), record.offset(), record.key(),
                    dltTopic(record.topic(), dltName), cause.getClass().getSimpleName(), cause.getMessage());
            dlt.accept(record, consumer, ex);
        };
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, new FixedBackOff(RETRY_INTERVAL_MS, MAX_RETRIES));
        // DeserializationException ya viene como no reintentable en Spring Kafka
        handler.addNotRetryableExceptions(InvalidEventException.class);
        handler.setRetryListeners((record, ex, attempt) ->
                log.warn("[KAFKA] Intento {} fallido | {}-{}@{} | {}", attempt, record.topic(), record.partition(),
                        record.offset(), NestedExceptionUtils.getMostSpecificCause(ex).getMessage()));
        return handler;
    }

    private Map<String, Object> dltProducerProps() {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        props.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, 5_000);
        return props;
    }

}
