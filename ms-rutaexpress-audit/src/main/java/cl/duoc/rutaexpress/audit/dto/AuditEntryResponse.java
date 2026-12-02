package cl.duoc.rutaexpress.audit.dto;

import cl.duoc.rutaexpress.audit.entity.AuditEntry;
import cl.duoc.rutaexpress.audit.entity.AuditSource;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonRawValue;

import java.time.Instant;

/**
 * Entrada de auditoria tal como la expone la API (nunca la entidad JPA).
 * details se devuelve como JSON anidado, no como texto escapado.
 */
public record AuditEntryResponse(
        Long id,
        AuditSource source,
        String eventId,
        String type,
        String entityType,
        String entityId,
        String action,
        Actor actor,
        Origin origin,
        @JsonRawValue String details,
        @JsonFormat(shape = JsonFormat.Shape.STRING) Instant occurredAt,
        @JsonFormat(shape = JsonFormat.Shape.STRING) Instant receivedAt
) {

    public record Actor(String id, String email, String role) {
    }

    public record Origin(String ip, String service) {
    }

    public static AuditEntryResponse from(AuditEntry entry) {
        return new AuditEntryResponse(
                entry.getId(),
                entry.getSource(),
                entry.getEventId(),
                entry.getType(),
                entry.getEntityType(),
                entry.getEntityId(),
                entry.getAction(),
                new Actor(entry.getActorId(), entry.getActorEmail(), entry.getActorRole()),
                new Origin(entry.getOriginIp(), entry.getOriginService()),
                entry.getDetails(),
                entry.getOccurredAt(),
                entry.getReceivedAt());
    }

}
