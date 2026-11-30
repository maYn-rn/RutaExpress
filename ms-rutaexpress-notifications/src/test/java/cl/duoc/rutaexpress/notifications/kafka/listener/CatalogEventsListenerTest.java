package cl.duoc.rutaexpress.notifications.kafka.listener;

import cl.duoc.rutaexpress.notifications.kafka.event.CatalogEventEnvelope;
import cl.duoc.rutaexpress.notifications.kafka.service.CatalogSnapshotService;
import cl.duoc.rutaexpress.notifications.messaging.support.InvalidMessageException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class CatalogEventsListenerTest {

    private final CatalogSnapshotService snapshotService = mock(CatalogSnapshotService.class);
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private final CatalogEventsListener listener = new CatalogEventsListener(snapshotService, objectMapper);

    @Test
    void jsonValidoSeDeserializaYSeDelegaAlServicio() {
        String json = """
                {"type":"SERVICE_UPDATED","eventId":"evt-1","timestamp":"2026-11-30T15:04:05Z",
                 "traceId":"trace-1","correlationId":"service-5",
                 "data":{"serviceId":5,"nombre":"Express","tipo":"EXPRESS","tarifaBase":4990,
                         "capacidadTotal":50,"capacidadDisponible":40}}
                """;

        listener.onCatalogEvent(record(json));

        ArgumentCaptor<CatalogEventEnvelope> captor = ArgumentCaptor.forClass(CatalogEventEnvelope.class);
        verify(snapshotService).apply(captor.capture());
        CatalogEventEnvelope envelope = captor.getValue();
        assertThat(envelope.type()).isEqualTo(CatalogEventEnvelope.SERVICE_UPDATED);
        assertThat(envelope.data().serviceId()).isEqualTo(5L);
        assertThat(envelope.data().nombre()).isEqualTo("Express");
        assertThat(envelope.data().capacidadDisponible()).isEqualTo(40);
    }

    @Test
    void jsonMalFormadoLanzaInvalidMessageException() {
        assertThatThrownBy(() -> listener.onCatalogEvent(record("{no es json")))
                .isInstanceOf(InvalidMessageException.class)
                .hasMessageContaining("JSON invalido en catalog-events");
        verify(snapshotService, never()).apply(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"eventId\":\"evt-2\",\"data\":{\"serviceId\":5}}",                     // sin type
            "{\"type\":\"SERVICE_CREATED\",\"eventId\":\"evt-2\"}",                   // sin data
            "{\"type\":\"SERVICE_CREATED\",\"eventId\":\"evt-2\",\"data\":{}}"        // sin serviceId
    })
    void sinTypeODataServiceIdLanzaInvalidMessageException(String json) {
        assertThatThrownBy(() -> listener.onCatalogEvent(record(json)))
                .isInstanceOf(InvalidMessageException.class)
                .hasMessageContaining("type o data.serviceId");
        verify(snapshotService, never()).apply(any());
    }

    private static ConsumerRecord<String, String> record(String value) {
        return new ConsumerRecord<>("catalog-events", 0, 3L, "5", value);
    }

}
