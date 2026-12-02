package cl.duoc.rutaexpress.report.messaging.kafka.listener;

import cl.duoc.rutaexpress.report.messaging.kafka.event.ShipmentEvent;
import cl.duoc.rutaexpress.report.messaging.kafka.event.ShipmentEventData;
import cl.duoc.rutaexpress.report.service.ReportService;
import cl.duoc.rutaexpress.report.support.TestEvents;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ShipmentEventsReportListenerTest {

    private static final ValidatorFactory VALIDATION = Validation.buildDefaultValidatorFactory();

    private final ReportService reportService = mock(ReportService.class);
    private final ShipmentEventsReportListener listener =
            new ShipmentEventsReportListener(reportService, new EventValidator(VALIDATION.getValidator()));

    @AfterAll
    static void close() {
        VALIDATION.close();
    }

    @Test
    void eventoValidoSeDelegaAlServicio() {
        ShipmentEvent event = TestEvents.created("e1", 10, 4L, "2026-12-02T10:00:00Z");
        when(reportService.apply(any())).thenReturn(ReportService.Result.APPLIED);

        listener.onShipmentEvent(new ConsumerRecord<>("shipments.events", 0, 0L, "10", event));

        verify(reportService).apply(event);
    }

    @Test
    void eventoSinCamposObligatoriosLanzaInvalidEventExceptionNoReintentable() {
        ShipmentEvent roto = new ShipmentEvent(null, null, null, null, null, null);

        assertThatThrownBy(() -> listener.onShipmentEvent(new ConsumerRecord<>("shipments.events", 1, 3L, "k", roto)))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("type es obligatorio")
                .hasMessageContaining("eventId es obligatorio")
                .hasMessageContaining("timestamp es obligatorio")
                .hasMessageContaining("data es obligatorio");
        verifyNoInteractions(reportService);
    }

    @Test
    void eventoSinEstadoNiEnvioEsInvalido() {
        ShipmentEvent valid = TestEvents.created("e1", 10, null, "2026-12-02T10:00:00Z");
        ShipmentEvent sinDatos = new ShipmentEvent(valid.type(), "e1", valid.timestamp(), null, null,
                new ShipmentEventData(null, " ", null, null, null, null, null, null, null, null, null));

        assertThatThrownBy(() -> listener.onShipmentEvent(new ConsumerRecord<>("shipments.events", 0, 0L, "k", sinDatos)))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("data.shipmentId es obligatorio")
                .hasMessageContaining("data.status es obligatorio");
        verifyNoInteractions(reportService);
    }

    @Test
    void mensajeNullEsInvalido() {
        assertThatThrownBy(() -> listener.onShipmentEvent(new ConsumerRecord<>("shipments.events", 0, 0L, "k", null)))
                .isInstanceOf(InvalidEventException.class);
        verifyNoInteractions(reportService);
    }

}
