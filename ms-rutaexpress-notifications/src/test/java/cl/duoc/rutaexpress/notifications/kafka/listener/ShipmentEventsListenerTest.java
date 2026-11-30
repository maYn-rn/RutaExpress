package cl.duoc.rutaexpress.notifications.kafka.listener;

import cl.duoc.rutaexpress.notifications.kafka.service.ShipmentAnalyticsService;
import cl.duoc.rutaexpress.notifications.messaging.event.EventEnvelope;
import cl.duoc.rutaexpress.notifications.messaging.support.InvalidMessageException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ShipmentEventsListenerTest {

    private final ShipmentAnalyticsService analyticsService = mock(ShipmentAnalyticsService.class);
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private final ShipmentEventsListener listener = new ShipmentEventsListener(analyticsService, objectMapper);

    @Test
    void jsonValidoSeDeserializaYSeDelegaAlServicio() {
        when(analyticsService.registerEvent(any())).thenReturn(4L);
        String json = """
                {"type":"SHIPMENT_STATUS_CHANGED","eventId":"evt-1","timestamp":"2026-11-30T15:04:05Z",
                 "traceId":"trace-1","correlationId":"shipment-7","campoNuevo":"se ignora",
                 "data":{"shipmentId":7,"estadoAnterior":"EN_TRANSITO","estado":"ENTREGADO","pesoKg":2.5}}
                """;

        listener.onShipmentEvent(record(json));

        ArgumentCaptor<EventEnvelope> captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(analyticsService).registerEvent(captor.capture());
        EventEnvelope envelope = captor.getValue();
        assertThat(envelope.type()).isEqualTo("SHIPMENT_STATUS_CHANGED");
        assertThat(envelope.eventId()).isEqualTo("evt-1");
        assertThat(envelope.timestamp()).isEqualTo(Instant.parse("2026-11-30T15:04:05Z"));
        assertThat(envelope.data().shipmentId()).isEqualTo(7L);
        assertThat(envelope.data().estado()).isEqualTo("ENTREGADO");
    }

    @Test
    void jsonMalFormadoLanzaInvalidMessageException() {
        assertThatThrownBy(() -> listener.onShipmentEvent(record("esto no es json")))
                .isInstanceOf(InvalidMessageException.class)
                .hasMessageContaining("JSON invalido en shipment-events");
        verify(analyticsService, never()).registerEvent(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"type\":\"SHIPMENT_CREATED\",\"eventId\":\"evt-2\"}",                                  // sin data
            "{\"type\":\"SHIPMENT_CREATED\",\"eventId\":\"evt-2\",\"data\":{\"shipmentId\":7}}",      // sin estado
            "{\"type\":\"SHIPMENT_CREATED\",\"eventId\":\"evt-2\",\"data\":{\"estado\":\"  \"}}"      // estado vacio
    })
    void sinDataEstadoLanzaInvalidMessageException(String json) {
        assertThatThrownBy(() -> listener.onShipmentEvent(record(json)))
                .isInstanceOf(InvalidMessageException.class)
                .hasMessageContaining("data.estado");
        verify(analyticsService, never()).registerEvent(any());
    }

    private static ConsumerRecord<String, String> record(String value) {
        return new ConsumerRecord<>("shipment-events", 1, 42L, "7", value);
    }

}
