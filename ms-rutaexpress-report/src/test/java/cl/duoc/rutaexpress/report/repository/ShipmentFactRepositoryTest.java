package cl.duoc.rutaexpress.report.repository;

import cl.duoc.rutaexpress.report.entity.ShipmentFact;
import cl.duoc.rutaexpress.report.entity.ShipmentStatuses;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.PageRequest;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** Consultas de agregacion de los KPIs contra H2. */
@DataJpaTest
class ShipmentFactRepositoryTest {

    private static final Instant FROM = Instant.parse("2026-12-02T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-02T23:59:59Z");

    @Autowired
    private ShipmentFactRepository repository;

    @BeforeEach
    void seed() {
        repository.saveAll(List.of(
                // dentro del rango
                fact(1, 4L, "Express", "2026-12-02T08:10:00Z", "ENTREGADO", "2026-12-02T10:10:00Z"),  // 2 h
                fact(2, 4L, "Express", "2026-12-02T08:40:00Z", "ENTREGADO", "2026-12-02T12:40:00Z"),  // 4 h
                fact(3, 5L, "Economico", "2026-12-02T09:05:00Z", "EN_TRANSITO", null),
                fact(4, null, null, "2026-12-02T09:30:00Z", "CREADO", null),
                fact(5, 5L, "Economico", "2026-12-02T11:00:00Z", "FALLIDO", null),
                fact(6, 4L, "Express", "2026-12-02T11:30:00Z", "CANCELADO", null),
                // fuera del rango (dia anterior), pero entregado dentro del rango
                fact(7, 6L, "Refrigerado", "2026-12-01T20:00:00Z", "ENTREGADO", "2026-12-02T02:00:00Z"), // 6 h
                // fila parcial: llego un cambio antes que la creacion
                fact(8, null, null, null, "ACEPTADO", null)));
    }

    @Test
    void cuentaLosEnviosCreadosEnElRango() {
        assertThat(repository.countByCreatedAtBetween(FROM, TO)).isEqualTo(6);
    }

    @Test
    void devuelveLosInstantesDeCreacionDelRango() {
        assertThat(repository.findCreatedAtBetween(FROM, TO)).hasSize(6)
                .doesNotContain(Instant.parse("2026-12-01T20:00:00Z"));
    }

    @Test
    void promedioDeLeadTimeDeLosEntregadosEnElRango() {
        // envios 1 (2 h), 2 (4 h) y 7 (6 h, creado ayer pero ENTREGADO hoy)
        assertThat(repository.averageLeadTimeSecondsDeliveredBetween(FROM, TO)).isEqualTo(4 * 3600.0);
    }

    @Test
    void promedioEsNullSiNoHayEntregasEnElRango() {
        assertThat(repository.averageLeadTimeSecondsDeliveredBetween(
                Instant.parse("2026-11-01T00:00:00Z"), Instant.parse("2026-11-02T00:00:00Z"))).isNull();
    }

    @Test
    void cuentaPorEstadoSoloLosNoFinales() {
        Map<String, Long> byStatus = new HashMap<>();
        repository.countByCurrentStatusIn(ShipmentStatuses.ACTIVE)
                .forEach(row -> byStatus.put(row.getStatus(), row.getTotal()));

        assertThat(byStatus).containsOnly(
                Map.entry("CREADO", 1L), Map.entry("ACEPTADO", 1L),
                Map.entry("EN_TRANSITO", 1L), Map.entry("FALLIDO", 1L));
    }

    @Test
    void rankingDeServiciosDelRangoOrdenadoPorUsoYLimitado() {
        assertThat(repository.topServices(FROM, TO, PageRequest.of(0, 5)))
                .extracting(ShipmentFactRepository.ServiceCount::getServiceId,
                        ShipmentFactRepository.ServiceCount::getServiceName,
                        ShipmentFactRepository.ServiceCount::getTotal)
                .containsExactly(tuple(4L, "Express", 3L), tuple(5L, "Economico", 2L));

        assertThat(repository.topServices(FROM, TO, PageRequest.of(0, 1))).hasSize(1);
    }

    private static ShipmentFact fact(long id, Long serviceId, String serviceName, String createdAt, String status,
                                     String deliveredAt) {
        ShipmentFact fact = ShipmentFact.builder()
                .shipmentId(id).serviceId(serviceId).serviceName(serviceName)
                .createdAt(createdAt != null ? Instant.parse(createdAt) : null)
                .currentStatus(status).lastStatusAt(Instant.parse("2026-12-02T12:00:00Z"))
                .deliveredAt(deliveredAt != null ? Instant.parse(deliveredAt) : null)
                .build();
        fact.recomputeLeadTime();
        return fact;
    }

}
