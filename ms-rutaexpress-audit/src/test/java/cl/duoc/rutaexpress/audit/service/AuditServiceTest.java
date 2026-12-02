package cl.duoc.rutaexpress.audit.service;

import cl.duoc.rutaexpress.audit.entity.AuditEntry;
import cl.duoc.rutaexpress.audit.entity.AuditSource;
import cl.duoc.rutaexpress.audit.repository.AuditEntryRepository;
import cl.duoc.rutaexpress.audit.support.TestEvents;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuditServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-02T22:00:00Z");

    private final AuditEntryRepository repository = mock(AuditEntryRepository.class);
    private final ObjectMapper objectMapper = Jackson2ObjectMapperBuilder.json().build();
    private final AuditService service = new AuditService(repository, objectMapper,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void mapeaYPersisteUnAuditEventConActorYOrigen() throws Exception {
        AuditService.Result result = service.record(TestEvents.auditStatusChanged("evt-a"));

        assertThat(result).isEqualTo(AuditService.Result.STORED);
        AuditEntry entry = saved();
        assertThat(entry.getSource()).isEqualTo(AuditSource.AUDIT_TIMELINE);
        assertThat(entry.getEventId()).isEqualTo("evt-a");
        assertThat(entry.getType()).isEqualTo("SHIPMENT_STATUS_CHANGED");
        assertThat(entry.getEntityType()).isEqualTo("SHIPMENT");
        assertThat(entry.getEntityId()).isEqualTo("8");
        assertThat(entry.getAction()).isEqualTo("STATUS_CHANGE");
        assertThat(entry.getActorId()).isEqualTo("u-123");
        assertThat(entry.getActorEmail()).isEqualTo("operador@rutaexpress.cl");
        assertThat(entry.getActorRole()).isEqualTo("Operador");
        assertThat(entry.getOriginIp()).isEqualTo("190.5.10.20");
        assertThat(entry.getOriginService()).isEqualTo("ms-rutaexpress-shipments");
        assertThat(entry.getOccurredAt()).isEqualTo(TestEvents.OCCURRED);
        assertThat(entry.getReceivedAt()).isEqualTo(NOW);
        JsonNode details = objectMapper.readTree(entry.getDetails());
        assertThat(details.at("/before/status").asText()).isEqualTo("CREADO");
        assertThat(details.at("/after/status").asText()).isEqualTo("ACEPTADO");
    }

    @Test
    void mapeaUnShipmentEventConActorSystemYEntityTypeShipment() throws Exception {
        service.record(TestEvents.shipmentStatusChanged("evt-s"));

        AuditEntry entry = saved();
        assertThat(entry.getSource()).isEqualTo(AuditSource.SHIPMENT_EVENTS);
        assertThat(entry.getEntityType()).isEqualTo("SHIPMENT");
        assertThat(entry.getEntityId()).isEqualTo("8");
        assertThat(entry.getAction()).isEqualTo("STATUS_CHANGE");
        assertThat(entry.getActorId()).isEqualTo("system");
        assertThat(entry.getActorEmail()).isEqualTo("system");
        assertThat(entry.getActorRole()).isEqualTo("system");
        assertThat(entry.getOriginService()).isEqualTo("ms-rutaexpress-shipments");
        JsonNode details = objectMapper.readTree(entry.getDetails());
        assertThat(details.at("/before/status").asText()).isEqualTo("CREADO");
        assertThat(details.at("/after/status").asText()).isEqualTo("ACEPTADO");
        assertThat(details.at("/shipment/destination").asText()).isEqualTo("Concepcion");
    }

    @Test
    void unShipmentCreadoTieneActionCreateYBeforeNull() throws Exception {
        service.record(TestEvents.shipmentCreated("evt-c"));

        AuditEntry entry = saved();
        assertThat(entry.getAction()).isEqualTo("CREATE");
        assertThat(objectMapper.readTree(entry.getDetails()).get("before").isNull()).isTrue();
    }

    @Test
    void ignoraUnEventoYaRegistradoSinError() {
        when(repository.existsBySourceAndEventId(AuditSource.AUDIT_TIMELINE, "evt-a")).thenReturn(true);

        AuditService.Result result = service.record(TestEvents.auditStatusChanged("evt-a"));

        assertThat(result).isEqualTo(AuditService.Result.DUPLICATE);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void siOtroHiloLoInsertaPrimeroElUniqueLoTrataComoDuplicado() {
        when(repository.saveAndFlush(any(AuditEntry.class)))
                .thenThrow(new DataIntegrityViolationException("uk_audit_source_event"));

        assertThat(service.record(TestEvents.shipmentStatusChanged("evt-s")))
                .isEqualTo(AuditService.Result.DUPLICATE);
    }

    @Test
    void elMismoEventIdEnDistintaFuenteNoEsDuplicado() {
        when(repository.existsBySourceAndEventId(AuditSource.AUDIT_TIMELINE, "same")).thenReturn(true);

        assertThat(service.record(TestEvents.shipmentStatusChanged("same"))).isEqualTo(AuditService.Result.STORED);
    }

    private AuditEntry saved() {
        ArgumentCaptor<AuditEntry> captor = ArgumentCaptor.forClass(AuditEntry.class);
        verify(repository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

}
