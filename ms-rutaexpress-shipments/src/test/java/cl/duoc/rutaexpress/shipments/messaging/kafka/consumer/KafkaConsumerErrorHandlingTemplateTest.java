package cl.duoc.rutaexpress.shipments.messaging.kafka.consumer;

import cl.duoc.rutaexpress.shipments.messaging.kafka.event.ShipmentEvent;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ValidationException;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.kafka.support.serializer.DeserializationException;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JsonDeserializer;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** La plantilla aun no se usa en produccion; aqui se fija su comportamiento para las fases 3 y 4. */
@SuppressWarnings("unchecked")
class KafkaConsumerErrorHandlingTemplateTest {

    @Test
    void dltEsTopicoPuntoConsumidorPuntoDltEnLaMismaParticion() {
        ConsumerRecord<String, String> record = new ConsumerRecord<>("shipments.events", 2, 41L, "7", "{}");

        TopicPartition destination = KafkaConsumerErrorHandlingTemplate.dltDestination("report")
                .apply(record, new RuntimeException("boom"));

        assertThat(destination).isEqualTo(new TopicPartition("shipments.events.report.DLT", 2));
        assertThat(KafkaConsumerErrorHandlingTemplate.dltTopic("audit.timeline", "audit"))
                .isEqualTo("audit.timeline.audit.DLT");
    }

    @Test
    void deserializadorTipadoSinHeadersDeTipoYConPaqueteConfiable() {
        Map<String, Object> props = KafkaConsumerErrorHandlingTemplate.consumerProps("b1:29092", "shipments-report",
                ShipmentEvent.class, "cl.duoc.rutaexpress.shipments.messaging.kafka.event");

        assertThat(props)
                .containsEntry(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class)
                .containsEntry(ErrorHandlingDeserializer.VALUE_DESERIALIZER_CLASS, JsonDeserializer.class)
                .containsEntry(JsonDeserializer.VALUE_DEFAULT_TYPE, ShipmentEvent.class.getName())
                .containsEntry(JsonDeserializer.USE_TYPE_INFO_HEADERS, false)
                .containsEntry(JsonDeserializer.TRUSTED_PACKAGES, "cl.duoc.rutaexpress.shipments.messaging.kafka.event")
                .containsEntry(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
    }

    @Test
    void erroresDeValidacionYDeserializacionNoSeReintentan() {
        DefaultErrorHandler handler = KafkaConsumerErrorHandlingTemplate.errorHandler(
                mock(KafkaOperations.class), "report");

        // removeClassification devuelve la clasificacion previa: false = no reintentable
        assertThat(handler.removeClassification(ValidationException.class)).isFalse();
        assertThat(handler.removeClassification(DeserializationException.class)).isFalse();
    }

    @Test
    void unErrorDeValidacionVaDirectoALaDltSinReintentos() {
        KafkaOperations<Object, Object> template = mock(KafkaOperations.class);
        when(template.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.completedFuture(null));
        DefaultErrorHandler handler = KafkaConsumerErrorHandlingTemplate.errorHandler(template, "report");
        ConsumerRecord<String, String> record = new ConsumerRecord<>("shipments.events", 1, 10L, "7", "{}");

        boolean recovered = handler.handleOne(new ConstraintViolationException("shipmentId es obligatorio", Set.of()),
                record, mock(Consumer.class), mock(MessageListenerContainer.class));

        assertThat(recovered).as("recuperado al primer intento").isTrue();
        ArgumentCaptor<ProducerRecord<Object, Object>> sent = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(template).send(sent.capture());
        assertThat(sent.getValue().topic()).isEqualTo("shipments.events.report.DLT");
        assertThat(sent.getValue().partition()).isEqualTo(1);
        assertThat(sent.getValue().key()).isEqualTo("7");
    }

}
