package cl.duoc.rutaexpress.shipments.messaging.kafka.producer;

import cl.duoc.rutaexpress.shipments.entity.Shipment;
import cl.duoc.rutaexpress.shipments.entity.ShipmentStatus;
import cl.duoc.rutaexpress.shipments.messaging.kafka.config.KafkaConfig.KafkaTopics;
import cl.duoc.rutaexpress.shipments.messaging.kafka.event.AuditEvent;
import cl.duoc.rutaexpress.shipments.messaging.kafka.event.EntityType;
import cl.duoc.rutaexpress.shipments.messaging.kafka.event.EventType;
import cl.duoc.rutaexpress.shipments.messaging.kafka.event.ShipmentEvent;
import cl.duoc.rutaexpress.shipments.web.ActorContext;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class ShipmentKafkaPublisherTest {

    private static final KafkaTopics TOPICS = new KafkaTopics("shipments.events", "audit.timeline");

    private final KafkaTemplate<String, ShipmentEvent> shipmentTemplate = mock(KafkaTemplate.class);
    private final KafkaTemplate<String, AuditEvent> auditTemplate = mock(KafkaTemplate.class);
    private final ShipmentKafkaPublisher publisher =
            new ShipmentKafkaPublisher(shipmentTemplate, auditTemplate, TOPICS, "ms-rutaexpress-shipments");

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void envioCreadoPublicaShipmentEventConKeyShipmentIdYAuditEventConKeyEventId() {
        givenSendOk();

        publisher.shipmentCreated(shipment(ShipmentStatus.CREADO));

        ArgumentCaptor<ShipmentEvent> event = ArgumentCaptor.forClass(ShipmentEvent.class);
        verify(shipmentTemplate).send(eq("shipments.events"), eq("7"), event.capture());
        assertThat(event.getValue().type()).isEqualTo(EventType.SHIPMENT_CREATED);
        assertThat(event.getValue().correlationId()).isEqualTo("shipment-7");
        assertThat(event.getValue().data().status()).isEqualTo("CREADO");
        assertThat(event.getValue().data().previousStatus()).isNull();
        assertThat(event.getValue().data().serviceId()).as("servicio del catalogo").isEqualTo(4L);
        assertThat(event.getValue().data().serviceName()).isEqualTo("Express Terrestre");

        ArgumentCaptor<String> auditKey = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<AuditEvent> audit = ArgumentCaptor.forClass(AuditEvent.class);
        verify(auditTemplate).send(eq("audit.timeline"), auditKey.capture(), audit.capture());
        assertThat(auditKey.getValue()).isEqualTo(audit.getValue().eventId());
        assertThat(audit.getValue().data().entityType()).isEqualTo(EntityType.SHIPMENT);
        assertThat(audit.getValue().data().entityId()).isEqualTo("7");
        assertThat(audit.getValue().data().action()).isEqualTo("CREATE");
        assertThat(audit.getValue().data().details()).containsEntry("before", null);
        // Ambos eventos de la operacion comparten traceId, pero no eventId
        assertThat(audit.getValue().traceId()).isEqualTo(event.getValue().traceId());
        assertThat(audit.getValue().eventId()).isNotEqualTo(event.getValue().eventId());
    }

    @Test
    void unEnvioSinServicioPublicaServiceIdYServiceNameNull() {
        givenSendOk();
        Shipment sinServicio = shipment(ShipmentStatus.CREADO);
        sinServicio.setServiceId(null);
        sinServicio.setServiceName(null);

        publisher.shipmentCreated(sinServicio);

        ArgumentCaptor<ShipmentEvent> event = ArgumentCaptor.forClass(ShipmentEvent.class);
        verify(shipmentTemplate).send(eq("shipments.events"), eq("7"), event.capture());
        assertThat(event.getValue().data().serviceId()).isNull();
        assertThat(event.getValue().data().serviceName()).isNull();
    }

    @Test
    void cambioDeEstadoIncluyeEstadoAnteriorMotivoYDetallesAntesDespues() {
        givenSendOk();

        publisher.shipmentStatusChanged(shipment(ShipmentStatus.FALLIDO), ShipmentStatus.EN_TRANSITO,
                "Destinatario ausente");

        ArgumentCaptor<ShipmentEvent> event = ArgumentCaptor.forClass(ShipmentEvent.class);
        verify(shipmentTemplate).send(eq("shipments.events"), eq("7"), event.capture());
        assertThat(event.getValue().type()).isEqualTo(EventType.SHIPMENT_STATUS_CHANGED);
        assertThat(event.getValue().data().previousStatus()).isEqualTo("EN_TRANSITO");
        assertThat(event.getValue().data().status()).isEqualTo("FALLIDO");
        assertThat(event.getValue().data().reason()).isEqualTo("Destinatario ausente");

        ArgumentCaptor<AuditEvent> audit = ArgumentCaptor.forClass(AuditEvent.class);
        verify(auditTemplate).send(eq("audit.timeline"), anyString(), audit.capture());
        assertThat(audit.getValue().data().action()).isEqualTo("STATUS_CHANGE");
        assertThat((Map<String, Object>) audit.getValue().data().details().get("before"))
                .containsEntry("status", "EN_TRANSITO");
        assertThat((Map<String, Object>) audit.getValue().data().details().get("after"))
                .containsEntry("status", "FALLIDO").containsEntry("reason", "Destinatario ausente");
    }

    @Test
    void elAuditEventLlevaElActorYOrigenDeLaPeticion() {
        givenSendOk();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(ActorContext.REQUEST_ATTRIBUTE,
                new ActorContext("user-1", "ana@rutaexpress.cl", "Operador", "10.0.0.5", "Mozilla/5.0"));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        publisher.shipmentCreated(shipment(ShipmentStatus.CREADO));

        ArgumentCaptor<AuditEvent> audit = ArgumentCaptor.forClass(AuditEvent.class);
        verify(auditTemplate).send(eq("audit.timeline"), anyString(), audit.capture());
        assertThat(audit.getValue().data().actorId()).isEqualTo("user-1");
        assertThat(audit.getValue().data().actorEmail()).isEqualTo("ana@rutaexpress.cl");
        assertThat(audit.getValue().data().actorRole()).isEqualTo("Operador");
        assertThat(audit.getValue().data().origin().ip()).isEqualTo("10.0.0.5");
        assertThat(audit.getValue().data().origin().userAgent()).isEqualTo("Mozilla/5.0");
        assertThat(audit.getValue().data().origin().service()).isEqualTo("ms-rutaexpress-shipments");
    }

    @Test
    void sinPeticionHttpElActorEsSystem() {
        givenSendOk();

        publisher.shipmentCreated(shipment(ShipmentStatus.CREADO));

        ArgumentCaptor<AuditEvent> audit = ArgumentCaptor.forClass(AuditEvent.class);
        verify(auditTemplate).send(eq("audit.timeline"), anyString(), audit.capture());
        assertThat(audit.getValue().data().actorId()).isEqualTo("system");
        assertThat(audit.getValue().data().actorEmail()).isEqualTo("unknown");
        assertThat(audit.getValue().data().origin().ip()).isEqualTo("unknown");
    }

    @Test
    void unFalloInmediatoDeKafkaNoLanzaExcepcionYNoImpideElAuditEvent() {
        when(shipmentTemplate.send(anyString(), anyString(), any(ShipmentEvent.class)))
                .thenThrow(new KafkaException("Kafka no responde (max.block.ms)"));
        when(auditTemplate.send(anyString(), anyString(), any(AuditEvent.class))).thenReturn(ok("audit.timeline"));

        assertThatCode(() -> publisher.shipmentCreated(shipment(ShipmentStatus.CREADO))).doesNotThrowAnyException();

        verify(auditTemplate).send(eq("audit.timeline"), anyString(), any(AuditEvent.class));
    }

    @Test
    void unFalloAsincronoDelBrokerNoLanzaExcepcion() {
        when(shipmentTemplate.send(anyString(), anyString(), any(ShipmentEvent.class)))
                .thenReturn(CompletableFuture.failedFuture(new KafkaException("NOT_ENOUGH_REPLICAS")));
        when(auditTemplate.send(anyString(), anyString(), any(AuditEvent.class)))
                .thenReturn(CompletableFuture.failedFuture(new KafkaException("timeout")));

        assertThatCode(() -> publisher.shipmentStatusChanged(shipment(ShipmentStatus.ACEPTADO),
                ShipmentStatus.CREADO, null)).doesNotThrowAnyException();
    }

    private void givenSendOk() {
        when(shipmentTemplate.send(anyString(), anyString(), any(ShipmentEvent.class))).thenReturn(ok("shipments.events"));
        when(auditTemplate.send(anyString(), anyString(), any(AuditEvent.class))).thenReturn(ok("audit.timeline"));
    }

    private static <T> CompletableFuture<SendResult<String, T>> ok(String topic) {
        RecordMetadata metadata = new RecordMetadata(new TopicPartition(topic, 0), 0, 0, 0, 0, 0);
        return CompletableFuture.completedFuture(new SendResult<>(new ProducerRecord<>(topic, null), metadata));
    }

    private static Shipment shipment(ShipmentStatus status) {
        return Shipment.builder().id(7L).origen("Santiago").destino("Valparaiso").pesoKg(new BigDecimal("2.5"))
                .clienteNombre("Ana").clienteEmail("ana@rutaexpress.cl").serviceId(4L).serviceName("Express Terrestre").estado(status).build();
    }

}
