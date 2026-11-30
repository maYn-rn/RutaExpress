package cl.duoc.rutaexpress.notifications.kafka.stats;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/** Ultima foto conocida de cada servicio del catalogo, armada desde catalog-events. */
@Entity
@Table(name = "catalog_snapshot")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CatalogSnapshot {

    @Id
    @Column(name = "service_id", length = 40)
    private String serviceId;

    private String nombre;

    @Column(name = "capacidad_disponible")
    private Integer capacidadDisponible;

    @Column(name = "tarifa_base")
    private BigDecimal tarifaBase;

    @Column(name = "last_updated", nullable = false)
    private Instant lastUpdated;

}
