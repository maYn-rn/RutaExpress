package cl.duoc.rutaexpress.audit.repository;

import cl.duoc.rutaexpress.audit.dto.AuditSearchCriteria;
import cl.duoc.rutaexpress.audit.entity.AuditEntry;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Filtros opcionales de GET /api/audit/events: solo se aplican los que vienen informados. */
public final class AuditEntrySpecifications {

    private AuditEntrySpecifications() {
    }

    public static Specification<AuditEntry> matching(AuditSearchCriteria criteria) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (hasText(criteria.actor())) {
                predicates.add(cb.equal(cb.lower(root.get("actorEmail")),
                        criteria.actor().trim().toLowerCase(Locale.ROOT)));
            }
            if (hasText(criteria.type())) {
                predicates.add(cb.equal(root.get("type"), criteria.type().trim()));
            }
            if (hasText(criteria.entityType())) {
                predicates.add(cb.equal(root.get("entityType"), criteria.entityType().trim()));
            }
            if (hasText(criteria.entityId())) {
                predicates.add(cb.equal(root.get("entityId"), criteria.entityId().trim()));
            }
            if (criteria.source() != null) {
                predicates.add(cb.equal(root.get("source"), criteria.source()));
            }
            if (criteria.from() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("occurredAt"), criteria.from()));
            }
            if (criteria.to() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("occurredAt"), criteria.to()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

}
