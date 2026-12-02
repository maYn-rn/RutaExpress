package cl.duoc.rutaexpress.report.repository;

import cl.duoc.rutaexpress.report.entity.ShipmentFact;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/** Consultas de agregacion de los KPIs. Los rangos son inclusivos [from, to]. */
public interface ShipmentFactRepository extends JpaRepository<ShipmentFact, Long> {

    /** Envios creados en el rango (totalShipments). */
    long countByCreatedAtBetween(Instant from, Instant to);

    /**
     * Instantes de creacion en el rango. Se agrupan por hora en Java: truncar
     * fechas a la hora no es portable entre MySQL y H2 (tests) en JPQL.
     */
    @Query("select f.createdAt from ShipmentFact f where f.createdAt >= :from and f.createdAt <= :to")
    List<Instant> findCreatedAtBetween(@Param("from") Instant from, @Param("to") Instant to);

    /** Promedio de lead time de los envios ENTREGADOS en el rango; null si no hay ninguno. */
    @Query("""
            select avg(f.leadTimeSeconds) from ShipmentFact f
            where f.deliveredAt >= :from and f.deliveredAt <= :to and f.leadTimeSeconds is not null""")
    Double averageLeadTimeSecondsDeliveredBetween(@Param("from") Instant from, @Param("to") Instant to);

    /** Conteo actual por estado, solo de los estados pedidos (los no finales). */
    @Query("""
            select f.currentStatus as status, count(f) as total from ShipmentFact f
            where f.currentStatus in :statuses group by f.currentStatus""")
    List<StatusCount> countByCurrentStatusIn(@Param("statuses") Collection<String> statuses);

    /**
     * Servicios mas usados por los envios creados en el rango, agrupados por serviceId
     * (desempate: serviceId ascendente). Los envios sin servicio se excluyen.
     */
    @Query("""
            select f.serviceId as serviceId, max(f.serviceName) as serviceName, count(f) as total
            from ShipmentFact f
            where f.serviceId is not null and f.createdAt >= :from and f.createdAt <= :to
            group by f.serviceId
            order by count(f) desc, f.serviceId asc""")
    List<ServiceCount> topServices(@Param("from") Instant from, @Param("to") Instant to, Pageable pageable);

    interface StatusCount {
        String getStatus();

        long getTotal();
    }

    interface ServiceCount {
        Long getServiceId();

        String getServiceName();

        long getTotal();
    }

}
