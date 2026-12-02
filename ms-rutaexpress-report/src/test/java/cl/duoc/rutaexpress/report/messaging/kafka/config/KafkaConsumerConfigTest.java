package cl.duoc.rutaexpress.report.messaging.kafka.config;

import cl.duoc.rutaexpress.report.messaging.kafka.event.ShipmentEvent;
import cl.duoc.rutaexpress.report.messaging.kafka.listener.InvalidEventException;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.PartitionInfo;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.kafka.support.serializer.DeserializationException;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JsonDeserializer;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Politica de errores: destino de la DLT, no reintentables y deserializacion tipada. */
@SuppressWarnings("unchecked")
class KafkaConsumerConfigTest {

    @Test
    void laDltEsShipmentsEventsReportDltEnLaMismaParticion() {
        var resolver = KafkaConsumerConfig.dltDestination("report");

        assertThat(resolver.apply(new ConsumerRecord<>("shipments.events", 2, 7L, "k", "v"), new RuntimeException()))
                .isEqualTo(new TopicPartition("shipments.events.report.DLT", 2));
        assertThat(resolver.apply(new ConsumerRecord<>("shipments.events", 1, 3L, "8", "v"), new RuntimeException()))
                .isEqualTo(new TopicPartition("shipments.events.report.DLT", 1));
    }

    @Test
    void invalidEventYDeserializacionNoSeReintentan() {
        DefaultErrorHandler handler = handlerWith(mock(KafkaOperations.class));

        // removeClassification devuelve la clasificacion previa: false = NO reintentable
        assertThat(handler.removeClassification(InvalidEventException.class)).isFalse();
        assertThat(handler.removeClassification(DeserializationException.class)).isFalse();
    }

    @Test
    void unEventoInvalidoVaALaDltAlPrimerIntentoConHeadersDeError() {
        KafkaOperations<Object, Object> template = mock(KafkaOperations.class);
        when(template.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.completedFuture(null));
        DefaultErrorHandler handler = handlerWith(template);
        ConsumerRecord<String, String> record = new ConsumerRecord<>("shipments.events", 1, 42L, "k1", "{\"roto\":true}");
        // El DLPR verifica (con el consumer) que la particion destino exista en la DLT
        Consumer<String, String> consumer = mock(Consumer.class);
        when(consumer.partitionsFor(eq("shipments.events.report.DLT"), any(Duration.class))).thenReturn(List.of(
                new PartitionInfo("shipments.events.report.DLT", 0, null, null, null),
                new PartitionInfo("shipments.events.report.DLT", 1, null, null, null),
                new PartitionInfo("shipments.events.report.DLT", 2, null, null, null)));

        boolean recovered = handler.handleOne(new InvalidEventException("type es obligatorio"), record,
                consumer, mock(MessageListenerContainer.class));

        assertThat(recovered).as("sin reintentos").isTrue();
        ArgumentCaptor<ProducerRecord<Object, Object>> sent = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(template).send(sent.capture());
        assertThat(sent.getValue().topic()).isEqualTo("shipments.events.report.DLT");
        assertThat(sent.getValue().partition()).as("misma particion que el original").isEqualTo(1);
        assertThat(sent.getValue().key()).isEqualTo("k1");
        RecordHeaders headers = (RecordHeaders) sent.getValue().headers();
        assertThat(new String(headers.lastHeader("kafka_dlt-exception-message").value(), StandardCharsets.UTF_8))
                .contains("type es obligatorio");
        assertThat(new String(headers.lastHeader("kafka_dlt-original-topic").value(), StandardCharsets.UTF_8))
                .isEqualTo("shipments.events");
    }

    @Test
    void unErrorTransitorioSeReintentaAntesDeIrALaDlt() {
        KafkaOperations<Object, Object> template = mock(KafkaOperations.class);
        DefaultErrorHandler handler = handlerWith(template);
        ConsumerRecord<String, String> record = new ConsumerRecord<>("shipments.events", 0, 1L, "k", "{}");

        boolean recovered = handler.handleOne(new IllegalStateException("BD caida"), record,
                mock(Consumer.class), mock(MessageListenerContainer.class));

        assertThat(recovered).as("primer fallo: se reintenta, no va a la DLT").isFalse();
    }

    @Test
    void consumidorConErrorHandlingDeserializerTipadoYSinAutoCommit() {
        Map<String, Object> props = KafkaConsumerConfig.consumerProps("b1:29092", ShipmentEvent.class);

        assertThat(props)
                .containsEntry(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class)
                .containsEntry(ErrorHandlingDeserializer.VALUE_DESERIALIZER_CLASS, JsonDeserializer.class)
                .containsEntry(JsonDeserializer.VALUE_DEFAULT_TYPE, ShipmentEvent.class.getName())
                .containsEntry(JsonDeserializer.USE_TYPE_INFO_HEADERS, false)
                .containsEntry(JsonDeserializer.TRUSTED_PACKAGES, "cl.duoc.rutaexpress.report.messaging.kafka.event")
                .containsEntry(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest")
                .containsEntry(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
    }

    @Test
    void noEsJsonSeConvierteEnDeserializationExceptionSinRomperElConsumidor() {
        try (ErrorHandlingDeserializer<ShipmentEvent> deserializer = new ErrorHandlingDeserializer<>()) {
            deserializer.configure(KafkaConsumerConfig.consumerProps("b1:29092", ShipmentEvent.class), false);
            RecordHeaders headers = new RecordHeaders();

            ShipmentEvent value = deserializer.deserialize("shipments.events", headers,
                    "no-es-json".getBytes(StandardCharsets.UTF_8));

            // Valor null + header con la excepcion: el contenedor lo envia al error handler -> DLT
            assertThat(value).isNull();
            assertThat(headers.lastHeader("springDeserializerExceptionValue")).isNotNull();
        }
    }

    private static DefaultErrorHandler handlerWith(KafkaOperations<?, ?> template) {
        return KafkaConsumerConfig.errorHandler(
                new DeadLetterPublishingRecoverer(template, KafkaConsumerConfig.dltDestination("report")), "report");
    }

}
