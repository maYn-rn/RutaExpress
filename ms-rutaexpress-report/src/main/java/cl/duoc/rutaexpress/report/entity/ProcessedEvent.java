package cl.duoc.rutaexpress.report.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Idempotencia: eventId ya aplicado a ShipmentFact. Se guarda en la MISMA
 * transaccion que el cambio del hecho, asi un evento nunca se cuenta dos veces
 * ni queda marcado sin haberse aplicado.
 */
@Entity
@Table(name = "processed_event")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProcessedEvent {

    @Id
    @Column(name = "event_id", length = 64)
    private String eventId;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

}
