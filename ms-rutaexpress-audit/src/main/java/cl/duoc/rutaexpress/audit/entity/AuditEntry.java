package cl.duoc.rutaexpress.audit.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Una entrada de la linea de tiempo de auditoria.
 *
 * Idempotencia: (source, event_id) es unico. Kafka entrega "al menos una vez",
 * asi que un mismo evento puede llegar dos veces (reintento, rebalanceo); el
 * segundo se descarta sin error.
 */
@Entity
@Table(name = "audit_entries",
        uniqueConstraints = @UniqueConstraint(name = "uk_audit_source_event", columnNames = {"source", "event_id"}),
        indexes = {
                @Index(name = "idx_audit_entity_id", columnList = "entity_id"),
                @Index(name = "idx_audit_occurred_at", columnList = "occurred_at"),
                @Index(name = "idx_audit_actor_email", columnList = "actor_email"),
                @Index(name = "idx_audit_type", columnList = "type")
        })
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private AuditSource source;

    @Column(name = "event_id", nullable = false, length = 64)
    private String eventId;

    /** SHIPMENT_CREATED, SHIPMENT_STATUS_CHANGED, SERVICE_CREATED, ... */
    @Column(nullable = false, length = 64)
    private String type;

    /** SHIPMENT o SERVICE */
    @Column(name = "entity_type", nullable = false, length = 32)
    private String entityType;

    @Column(name = "entity_id", nullable = false, length = 64)
    private String entityId;

    /** CREATE, UPDATE, DELETE, STATUS_CHANGE */
    @Column(length = 32)
    private String action;

    @Column(name = "actor_id")
    private String actorId;

    @Column(name = "actor_email")
    private String actorEmail;

    @Column(name = "actor_role", length = 64)
    private String actorRole;

    @Column(name = "origin_ip", length = 64)
    private String originIp;

    @Column(name = "origin_service", length = 128)
    private String originService;

    /** JSON (como texto) con el antes/despues o los datos del evento. */
    @Column(columnDefinition = "TEXT")
    private String details;

    /** Momento en que ocurrio el hecho (timestamp del evento). */
    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    /** Momento en que este servicio lo recibio. */
    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

}
