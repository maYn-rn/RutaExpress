package cl.duoc.rutaexpress.audit.messaging.kafka.listener;

import cl.duoc.rutaexpress.audit.messaging.kafka.event.AuditEvent;
import cl.duoc.rutaexpress.audit.messaging.kafka.event.AuditEventData;
import cl.duoc.rutaexpress.audit.messaging.kafka.event.EntityType;
import cl.duoc.rutaexpress.audit.messaging.kafka.event.ShipmentEvent;
import cl.duoc.rutaexpress.audit.service.AuditService;
import cl.duoc.rutaexpress.audit.support.TestEvents;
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

/** Los listeners solo validan y delegan: un evento invalido no llega al servicio. */
class AuditListenersTest {

    private static final ValidatorFactory VALIDATION = Validation.buildDefaultValidatorFactory();

    private final AuditService auditService = mock(AuditService.class);
    private final EventValidator validator = new EventValidator(VALIDATION.getValidator());
    private final AuditTimelineListener auditListener = new AuditTimelineListener(auditService, validator);
    private final ShipmentEventsAuditListener shipmentListener = new ShipmentEventsAuditListener(auditService, validator);

    @AfterAll
    static void close() {
        VALIDATION.close();
    }

    @Test
    void auditEventValidoSeDelegaAlServicio() {
        AuditEvent event = TestEvents.auditStatusChanged("evt-1");
        when(auditService.record(any(AuditEvent.class))).thenReturn(AuditService.Result.STORED);

        auditListener.onAuditEvent(new ConsumerRecord<>("audit.timeline", 0, 0L, "evt-1", event));

        verify(auditService).record(event);
    }

    @Test
    void shipmentEventValidoSeDelegaAlServicio() {
        ShipmentEvent event = TestEvents.shipmentStatusChanged("evt-2");
        when(auditService.record(any(ShipmentEvent.class))).thenReturn(AuditService.Result.STORED);

        shipmentListener.onShipmentEvent(new ConsumerRecord<>("shipments.events", 0, 0L, "8", event));

        verify(auditService).record(event);
    }

    @Test
    void auditEventSinCamposObligatoriosLanzaInvalidEventException() {
        // Es lo que produce {"roto":true}: JSON valido, pero sin type/eventId/timestamp/data
        AuditEvent roto = new AuditEvent(null, null, null, null, null, null);

        assertThatThrownBy(() -> auditListener.onAuditEvent(new ConsumerRecord<>("audit.timeline", 1, 5L, "k", roto)))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("type es obligatorio")
                .hasMessageContaining("eventId es obligatorio")
                .hasMessageContaining("timestamp es obligatorio")
                .hasMessageContaining("data es obligatorio");
        verifyNoInteractions(auditService);
    }

    @Test
    void validaTambienLosCamposAnidadosDeData() {
        AuditEvent sinEntidad = new AuditEvent(TestEvents.auditStatusChanged("e").type(), "e", TestEvents.OCCURRED,
                null, null, new AuditEventData(EntityType.SERVICE, " ", null, null, null, null, null, null));

        assertThatThrownBy(() -> auditListener.onAuditEvent(new ConsumerRecord<>("audit.timeline", 0, 0L, "e", sinEntidad)))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("data.entityId es obligatorio")
                .hasMessageContaining("data.action es obligatorio");
        verifyNoInteractions(auditService);
    }

    @Test
    void shipmentEventSinShipmentIdLanzaInvalidEventException() {
        ShipmentEvent valid = TestEvents.shipmentStatusChanged("evt-3");
        ShipmentEvent sinId = new ShipmentEvent(valid.type(), valid.eventId(), valid.timestamp(), null, null,
                new cl.duoc.rutaexpress.audit.messaging.kafka.event.ShipmentEventData(null, "ACEPTADO",
                        null, null, null, null, null, null, null, null, null));

        assertThatThrownBy(() -> shipmentListener.onShipmentEvent(
                new ConsumerRecord<>("shipments.events", 0, 0L, "8", sinId)))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("data.shipmentId es obligatorio");
        verifyNoInteractions(auditService);
    }

    @Test
    void mensajeNullLanzaInvalidEventException() {
        assertThatThrownBy(() -> auditListener.onAuditEvent(new ConsumerRecord<>("audit.timeline", 0, 0L, "k", null)))
                .isInstanceOf(InvalidEventException.class);
        verifyNoInteractions(auditService);
    }

}
