package cl.duoc.rutaexpress.audit.repository;

import cl.duoc.rutaexpress.audit.entity.AuditEntry;
import cl.duoc.rutaexpress.audit.entity.AuditSource;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

public interface AuditEntryRepository extends JpaRepository<AuditEntry, Long>, JpaSpecificationExecutor<AuditEntry> {

    boolean existsBySourceAndEventId(AuditSource source, String eventId);

    /** Linea de tiempo de una entidad, de lo mas antiguo a lo mas reciente. */
    List<AuditEntry> findByEntityTypeAndEntityIdOrderByOccurredAtAscIdAsc(String entityType, String entityId);

}
