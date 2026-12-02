package cl.duoc.rutaexpress.catalog.messaging.kafka.producer;

import cl.duoc.rutaexpress.catalog.entity.Service;
import cl.duoc.rutaexpress.catalog.messaging.kafka.config.KafkaConfig.KafkaTopics;
import cl.duoc.rutaexpress.catalog.messaging.kafka.event.AuditEvent;
import cl.duoc.rutaexpress.catalog.messaging.kafka.event.EntityType;
import cl.duoc.rutaexpress.catalog.messaging.kafka.event.EventType;
import cl.duoc.rutaexpress.catalog.web.ActorContext;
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
class CatalogAuditPublisherTest {

    private final KafkaTemplate<String, AuditEvent> template = mock(KafkaTemplate.class);
    private final CatalogAuditPublisher publisher =
            new CatalogAuditPublisher(template, new KafkaTopics("audit.timeline"), "ms-rutaexpress-catalog");

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void altaPublicaEnAuditTimelineConKeyEventIdYEntityTypeService() {
        givenSendOk();

        publisher.serviceCreated(service(1000, 50));

        AuditEvent event = captured();
        assertThat(event.type()).isEqualTo(EventType.SERVICE_CREATED);
        assertThat(event.correlationId()).isEqualTo("service-4");
        assertThat(event.data().entityType()).isEqualTo(EntityType.SERVICE);
        assertThat(event.data().entityId()).isEqualTo("4");
        assertThat(event.data().action()).isEqualTo("CREATE");
        assertThat(event.data().details()).containsEntry("before", null);
        assertThat((Map<String, Object>) event.data().details().get("after")).containsEntry("name", "Express");
        assertThat(event.data().origin().service()).isEqualTo("ms-rutaexpress-catalog");
    }

    @Test
    void modificacionSoloIncluyeLosCamposQueCambiaron() {
        givenSendOk();
        Map<String, Object> before = CatalogAuditPublisher.snapshot(service(1000, 50));

        publisher.serviceUpdated(before, service(1200, 50));

        AuditEvent event = captured();
        assertThat(event.type()).isEqualTo(EventType.SERVICE_UPDATED);
        assertThat(event.data().action()).isEqualTo("UPDATE");
        assertThat((Map<String, Object>) event.data().details().get("before")).containsExactly(Map.entry("baseRate", "1000"));
        assertThat((Map<String, Object>) event.data().details().get("after")).containsExactly(Map.entry("baseRate", "1200"));
    }

    @Test
    void laMismaTarifaConDistintaEscalaNoCuentaComoCambio() {
        givenSendOk();
        Service fromDb = service(1000, 50);
        fromDb.setTarifaBase(new BigDecimal("1000.00"));         // como la devuelve MySQL DECIMAL(…,2)
        Map<String, Object> before = CatalogAuditPublisher.snapshot(fromDb);

        publisher.serviceUpdated(before, service(1000, 40));      // request con "1000"

        AuditEvent event = captured();
        assertThat((Map<String, Object>) event.data().details().get("before"))
                .containsExactly(Map.entry("availableCapacity", 50));
        assertThat((Map<String, Object>) event.data().details().get("after"))
                .containsExactly(Map.entry("availableCapacity", 40));
    }

    @Test
    void bajaGuardaLaUltimaFotoEnBefore() {
        givenSendOk();

        publisher.serviceDeleted(service(1000, 50));

        AuditEvent event = captured();
        assertThat(event.type()).isEqualTo(EventType.SERVICE_DELETED);
        assertThat(event.data().action()).isEqualTo("DELETE");
        assertThat((Map<String, Object>) event.data().details().get("before")).containsEntry("availableCapacity", 50);
        assertThat(event.data().details()).containsEntry("after", null);
    }

    @Test
    void usaElActorDeLaPeticion() {
        givenSendOk();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(ActorContext.REQUEST_ATTRIBUTE,
                new ActorContext("user-9", "admin@rutaexpress.cl", "Admin", "10.0.0.9", "curl/8"));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        publisher.serviceCreated(service(1000, 50));

        AuditEvent event = captured();
        assertThat(event.data().actorId()).isEqualTo("user-9");
        assertThat(event.data().actorRole()).isEqualTo("Admin");
        assertThat(event.data().origin().ip()).isEqualTo("10.0.0.9");
    }

    @Test
    void unFalloDeKafkaNoLanzaExcepcion() {
        when(template.send(anyString(), anyString(), any(AuditEvent.class)))
                .thenThrow(new KafkaException("Kafka no responde"));
        assertThatCode(() -> publisher.serviceDeleted(service(1000, 50))).doesNotThrowAnyException();

        when(template.send(anyString(), anyString(), any(AuditEvent.class)))
                .thenReturn(CompletableFuture.failedFuture(new KafkaException("NOT_ENOUGH_REPLICAS")));
        assertThatCode(() -> publisher.serviceCreated(service(1000, 50))).doesNotThrowAnyException();
    }

    private AuditEvent captured() {
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<AuditEvent> event = ArgumentCaptor.forClass(AuditEvent.class);
        verify(template).send(eq("audit.timeline"), key.capture(), event.capture());
        assertThat(key.getValue()).as("key = eventId").isEqualTo(event.getValue().eventId());
        return event.getValue();
    }

    private void givenSendOk() {
        RecordMetadata metadata = new RecordMetadata(new TopicPartition("audit.timeline", 0), 0, 0, 0, 0, 0);
        when(template.send(anyString(), anyString(), any(AuditEvent.class))).thenReturn(CompletableFuture
                .completedFuture(new SendResult<>(new ProducerRecord<>("audit.timeline", null), metadata)));
    }

    private static Service service(int baseRate, int available) {
        return Service.builder().id(4L).nombre("Express").tipo("TERRESTRE").tarifaBase(new BigDecimal(baseRate))
                .capacidadTotal(100).capacidadDisponible(available).build();
    }

}
