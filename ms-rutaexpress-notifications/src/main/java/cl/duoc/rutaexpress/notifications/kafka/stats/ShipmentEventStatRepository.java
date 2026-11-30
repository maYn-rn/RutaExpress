package cl.duoc.rutaexpress.notifications.kafka.stats;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ShipmentEventStatRepository extends JpaRepository<ShipmentEventStat, Long> {

    Optional<ShipmentEventStat> findByStatus(String status);

    List<ShipmentEventStat> findAllByOrderByEventCountDesc();

    /**
     * Incremento atomico en la BD (sin leer-modificar-escribir en memoria), para
     * que varios hilos consumidores no se pisen al contar el mismo estado.
     *
     * @return filas actualizadas (0 si el estado aun no tiene fila)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update ShipmentEventStat s set s.eventCount = s.eventCount + 1, s.lastEventAt = :at "
            + "where s.status = :status")
    int incrementCount(@Param("status") String status, @Param("at") Instant at);

}
