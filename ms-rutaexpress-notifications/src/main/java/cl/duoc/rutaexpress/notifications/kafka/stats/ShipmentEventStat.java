package cl.duoc.rutaexpress.notifications.kafka.stats;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Cuantos eventos de envio se han recibido por cada estado (CREADO, ACEPTADO, ...). */
@Entity
@Table(name = "shipment_event_stat")
@Getter
@NoArgsConstructor
public class ShipmentEventStat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 40)
    private String status;

    @Column(name = "event_count", nullable = false)
    private long eventCount;

    @Column(name = "last_event_at", nullable = false)
    private Instant lastEventAt;

    public static ShipmentEventStat first(String status, Instant at) {
        ShipmentEventStat stat = new ShipmentEventStat();
        stat.status = status;
        stat.eventCount = 1;
        stat.lastEventAt = at;
        return stat;
    }

    public void registerEvent(Instant at) {
        eventCount++;
        lastEventAt = at;
    }

}
