package cl.duoc.rutaexpress.audit.dto;

import cl.duoc.rutaexpress.audit.entity.AuditSource;

import java.time.Instant;

/** Filtros opcionales de busqueda (null = sin filtro). from/to son inclusivos sobre occurredAt. */
public record AuditSearchCriteria(
        String actor,
        String type,
        String entityType,
        String entityId,
        AuditSource source,
        Instant from,
        Instant to
) {
}
