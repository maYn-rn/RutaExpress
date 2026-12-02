package cl.duoc.rutaexpress.report.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.Instant;

/**
 * Hecho de un envio para reportes: una fila por envio, construida a partir de
 * los eventos de shipments.events (que pueden llegar fuera de orden).
 *
 * - createdAt: timestamp del SHIPMENT_CREATED (null si aun no llega).
 * - currentStatus / lastStatusAt: el estado del evento mas reciente visto.
 * - deliveredAt: timestamp del evento que llevo el envio a ENTREGADO.
 * - leadTimeSeconds: deliveredAt - createdAt, cuando se conocen ambos.
 */
@Entity
@Table(name = "shipment_fact", indexes = {
        @Index(name = "idx_fact_created_at", columnList = "created_at"),
        @Index(name = "idx_fact_delivered_at", columnList = "delivered_at"),
        @Index(name = "idx_fact_current_status", columnList = "current_status"),
        @Index(name = "idx_fact_service_id", columnList = "service_id")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShipmentFact {

    @Id
    @Column(name = "shipment_id")
    private Long shipmentId;

    @Column(name = "service_id")
    private Long serviceId;

    @Column(name = "service_name")
    private String serviceName;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "current_status", length = 32)
    private String currentStatus;

    @Column(name = "last_status_at")
    private Instant lastStatusAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Column(name = "lead_time_seconds")
    private Long leadTimeSeconds;

    /** Recalcula el lead time; se llama tras cada evento porque creacion y entrega pueden llegar en cualquier orden. */
    public void recomputeLeadTime() {
        if (createdAt != null && deliveredAt != null) {
            leadTimeSeconds = Math.max(0L, Duration.between(createdAt, deliveredAt).getSeconds());
        } else {
            leadTimeSeconds = null;
        }
    }

}
