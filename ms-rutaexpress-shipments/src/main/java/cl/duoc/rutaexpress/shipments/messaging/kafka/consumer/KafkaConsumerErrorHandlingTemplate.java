package cl.duoc.rutaexpress.shipments.messaging.kafka.consumer;

import jakarta.validation.ValidationException;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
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
 * PLANTILLA (aun no se usa en produccion) de la politica de errores para los
 * consumidores Kafka de las fases 3 y 4. Ver docs/README-fase2-kafka.md.
 *
 * No es un @Configuration a proposito: no crea beans. Cada consumidor la usara
 * desde su propia configuracion, por ejemplo:
 * <pre>
 * ConsumerFactory&lt;String, ShipmentEvent&gt; cf = KafkaConsumerErrorHandlingTemplate.consumerFactory(
 *         bootstrap, "shipments-report", ShipmentEvent.class, "cl.duoc.rutaexpress.notifications.messaging.kafka.event");
 * DefaultErrorHandler eh = KafkaConsumerErrorHandlingTemplate.errorHandler(
 *         KafkaConsumerErrorHandlingTemplate.dltTemplates(bootstrap), "report");
 * factory.setConsumerFactory(cf);
 * factory.setCommonErrorHandler(eh);
 * </pre>
 *
 * Politica:
 * 1. Deserializacion: ErrorHandlingDeserializer envuelve a JsonDeserializer.
 *    Un JSON roto no tumba el consumidor (no hay "poison pill" en bucle): llega
 *    como DeserializationException y va directo a la DLT con sus bytes originales.
 *    El tipo se fija con VALUE_DEFAULT_TYPE (USE_TYPE_INFO_HEADERS=false), porque
 *    los productores no envian __TypeId__; TRUSTED_PACKAGES limita las clases
 *    que puede instanciar al paquete local de eventos.
 * 2. Reintentos: FixedBackOff(1000, 2) = 1 intento + 2 reintentos con 1 s entre
 *    cada uno, en el mismo hilo y sin perder el orden de la particion.
 * 3. No reintentables (directo a la DLT): errores de deserializacion y de
 *    validacion (jakarta ValidationException/ConstraintViolationException y
 *    MethodArgumentNotValidException de @Valid @Payload): reintentar un mensaje
 *    invalido siempre falla igual.
 * 4. DLT: &lt;topico&gt;.&lt;consumidor&gt;.DLT en la MISMA particion del original
 *    (por eso las DLT tienen 3 particiones), ej. shipments.events.report.DLT.
 *    Cada consumidor tiene su propia DLT para reprocesar solo lo suyo.
 * 5. Log [KAFKA-DLT] con topico, particion, offset, key, destino y causa raiz.
 */
@Slf4j
public final class KafkaConsumerErrorHandlingTemplate {

    public static final long BACKOFF_INTERVAL_MS = 1_000L;
    public static final long BACKOFF_MAX_RETRIES = 2L;

    private KafkaConsumerErrorHandlingTemplate() {
    }

    /** Propiedades del consumidor con ErrorHandlingDeserializer + JsonDeserializer tipado. */
    public static Map<String, Object> consumerProps(String bootstrapServers, String groupId,
                                                    Class<?> valueType, String trustedPackage) {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class);
        props.put(ErrorHandlingDeserializer.KEY_DESERIALIZER_CLASS, StringDeserializer.class);
        props.put(ErrorHandlingDeserializer.VALUE_DESERIALIZER_CLASS, JsonDeserializer.class);
        props.put(JsonDeserializer.VALUE_DEFAULT_TYPE, valueType.getName());
        props.put(JsonDeserializer.USE_TYPE_INFO_HEADERS, false);
        props.put(JsonDeserializer.TRUSTED_PACKAGES, trustedPackage);
        return props;
    }

    public static <T> ConsumerFactory<String, T> consumerFactory(String bootstrapServers, String groupId,
                                                                 Class<T> valueType, String trustedPackage) {
        return new DefaultKafkaConsumerFactory<>(consumerProps(bootstrapServers, groupId, valueType, trustedPackage));
    }

    /** &lt;topico&gt;.&lt;consumidor&gt;.DLT, misma particion que el mensaje original. */
    public static BiFunction<ConsumerRecord<?, ?>, Exception, TopicPartition> dltDestination(String consumerName) {
        return (record, ex) -> new TopicPartition(dltTopic(record.topic(), consumerName), record.partition());
    }

    public static String dltTopic(String topic, String consumerName) {
        return topic + "." + consumerName + ".DLT";
    }

    /**
     * Plantillas para publicar en la DLT, en orden: si el mensaje no se pudo
     * deserializar, el recoverer publica los bytes originales (byte[]); si no,
     * re-publica el objeto como JSON. El orden importa (LinkedHashMap): byte[]
     * tambien es un Object.
     */
    public static Map<Class<?>, KafkaOperations<?, ?>> dltTemplates(String bootstrapServers) {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);

        // Instancias ya creadas no reciben configure(props): el "sin __TypeId__" se fija con el setter.
        JsonSerializer<Object> json = new JsonSerializer<>();
        json.setAddTypeInfo(false);

        Map<Class<?>, KafkaOperations<?, ?>> templates = new LinkedHashMap<>();
        templates.put(byte[].class, new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(props,
                new StringSerializer(), new ByteArraySerializer())));
        templates.put(Object.class, new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(props,
                new StringSerializer(), json)));
        return templates;
    }

    public static DefaultErrorHandler errorHandler(Map<Class<?>, KafkaOperations<?, ?>> dltTemplates,
                                                   String consumerName) {
        return errorHandler(new DeadLetterPublishingRecoverer(dltTemplates, dltDestination(consumerName)),
                consumerName);
    }

    public static DefaultErrorHandler errorHandler(KafkaOperations<?, ?> dltTemplate, String consumerName) {
        return errorHandler(new DeadLetterPublishingRecoverer(dltTemplate, dltDestination(consumerName)),
                consumerName);
    }

    private static DefaultErrorHandler errorHandler(DeadLetterPublishingRecoverer dlt, String consumerName) {
        ConsumerRecordRecoverer loggingRecoverer = (record, ex) -> {
            Throwable cause = NestedExceptionUtils.getMostSpecificCause(ex);
            log.error("[KAFKA-DLT] consumidor={} topico={} particion={} offset={} key={} -> {} | causa: {}: {}",
                    consumerName, record.topic(), record.partition(), record.offset(), record.key(),
                    dltTopic(record.topic(), consumerName), cause.getClass().getSimpleName(), cause.getMessage());
            dlt.accept(record, ex);
        };
        DefaultErrorHandler handler = new DefaultErrorHandler(loggingRecoverer,
                new FixedBackOff(BACKOFF_INTERVAL_MS, BACKOFF_MAX_RETRIES));
        // DeserializationException y MethodArgumentNotValidException ya vienen como no reintentables;
        // se agregan las de validacion manual (ConstraintViolationException extiende ValidationException).
        handler.addNotRetryableExceptions(ValidationException.class);
        return handler;
    }

}
