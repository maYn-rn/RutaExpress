package cl.duoc.rutaexpress.audit.repository;

import cl.duoc.rutaexpress.audit.dto.AuditSearchCriteria;
import cl.duoc.rutaexpress.audit.entity.AuditEntry;
import cl.duoc.rutaexpress.audit.entity.AuditSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
class AuditEntryRepositoryTest {

    private static final Sort NEWEST = Sort.by(Sort.Order.desc("occurredAt"), Sort.Order.desc("id"));

    @Autowired
    private AuditEntryRepository repository;

    @BeforeEach
    void seed() {
        repository.saveAll(List.of(
                entry(AuditSource.AUDIT_TIMELINE, "a1", "SHIPMENT_CREATED", "SHIPMENT", "8", "ana@rutaexpress.cl", "2026-12-01T10:00:00Z"),
                entry(AuditSource.SHIPMENT_EVENTS, "s1", "SHIPMENT_CREATED", "SHIPMENT", "8", "system", "2026-12-01T10:00:01Z"),
                entry(AuditSource.AUDIT_TIMELINE, "a2", "SHIPMENT_STATUS_CHANGED", "SHIPMENT", "8", "Ana@RutaExpress.cl", "2026-12-02T09:00:00Z"),
                entry(AuditSource.AUDIT_TIMELINE, "a3", "SERVICE_UPDATED", "SERVICE", "4", "admin@rutaexpress.cl", "2026-12-03T12:00:00Z"),
                entry(AuditSource.AUDIT_TIMELINE, "a4", "SHIPMENT_CREATED", "SHIPMENT", "9", "ana@rutaexpress.cl", "2026-12-04T08:00:00Z")));
    }

    @Test
    void sinFiltrosDevuelveTodoDeLoMasRecienteALoMasAntiguo() {
        Page<AuditEntry> page = search(criteria(null, null, null, null, null, null, null), 0, 10);

        assertThat(page.getContent()).extracting(AuditEntry::getEventId).containsExactly("a4", "a3", "a2", "s1", "a1");
    }

    @Test
    void filtraPorActorSinDistinguirMayusculas() {
        assertThat(search(criteria("ANA@rutaexpress.cl", null, null, null, null, null, null), 0, 10).getContent())
                .extracting(AuditEntry::getEventId).containsExactly("a4", "a2", "a1");
    }

    @Test
    void combinaTypeEntityTypeEntityIdYSource() {
        assertThat(search(criteria(null, "SHIPMENT_CREATED", "SHIPMENT", "8", AuditSource.SHIPMENT_EVENTS, null, null),
                0, 10).getContent()).extracting(AuditEntry::getEventId).containsExactly("s1");
    }

    @Test
    void filtraPorRangoDeFechasInclusivo() {
        assertThat(search(criteria(null, null, null, null, null,
                Instant.parse("2026-12-02T09:00:00Z"), Instant.parse("2026-12-03T12:00:00Z")), 0, 10).getContent())
                .extracting(AuditEntry::getEventId).containsExactly("a3", "a2");
    }

    @Test
    void paginaRespetandoElOrden() {
        Page<AuditEntry> second = search(criteria(null, null, null, null, null, null, null), 1, 2);

        assertThat(second.getTotalElements()).isEqualTo(5);
        assertThat(second.getTotalPages()).isEqualTo(3);
        assertThat(second.getContent()).extracting(AuditEntry::getEventId).containsExactly("a2", "s1");
    }

    @Test
    void timelineDeUnEnvioEnOrdenCronologico() {
        assertThat(repository.findByEntityTypeAndEntityIdOrderByOccurredAtAscIdAsc("SHIPMENT", "8"))
                .extracting(AuditEntry::getEventId).containsExactly("a1", "s1", "a2");
    }

    @Test
    void elUniqueSourceEventIdImpideDuplicados() {
        assertThat(repository.existsBySourceAndEventId(AuditSource.AUDIT_TIMELINE, "a1")).isTrue();
        assertThat(repository.existsBySourceAndEventId(AuditSource.SHIPMENT_EVENTS, "a1")).isFalse();

        assertThatThrownBy(() -> repository.saveAndFlush(
                entry(AuditSource.AUDIT_TIMELINE, "a1", "SHIPMENT_CREATED", "SHIPMENT", "8", "x", "2026-12-05T00:00:00Z")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private Page<AuditEntry> search(AuditSearchCriteria criteria, int page, int size) {
        return repository.findAll(AuditEntrySpecifications.matching(criteria), PageRequest.of(page, size, NEWEST));
    }

    private static AuditSearchCriteria criteria(String actor, String type, String entityType, String entityId,
                                                AuditSource source, Instant from, Instant to) {
        return new AuditSearchCriteria(actor, type, entityType, entityId, source, from, to);
    }

    private static AuditEntry entry(AuditSource source, String eventId, String type, String entityType,
                                    String entityId, String actorEmail, String occurredAt) {
        return AuditEntry.builder().source(source).eventId(eventId).type(type).entityType(entityType)
                .entityId(entityId).action("CREATE").actorId("x").actorEmail(actorEmail).actorRole("r")
                .details("{}").occurredAt(Instant.parse(occurredAt)).receivedAt(Instant.parse(occurredAt))
                .build();
    }

}
