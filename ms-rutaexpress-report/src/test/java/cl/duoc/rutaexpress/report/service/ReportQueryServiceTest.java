package cl.duoc.rutaexpress.report.service;

import cl.duoc.rutaexpress.report.dto.KpiResponse;
import cl.duoc.rutaexpress.report.dto.TopServicesResponse;
import cl.duoc.rutaexpress.report.entity.ShipmentFact;
import cl.duoc.rutaexpress.report.exception.InvalidRangeException;
import cl.duoc.rutaexpress.report.repository.ShipmentFactRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** KPIs y ranking calculados sobre H2 con el reloj fijo en 2026-12-02T14:37Z. */
@DataJpaTest
@Import({ReportQueryService.class, ReportQueryServiceTest.FixedClock.class})
class ReportQueryServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-02T14:37:00Z");

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @Autowired
    private ReportQueryService service;

    @Autowired
    private ShipmentFactRepository repository;

    @Test
    void last24hTiene24HorasConLasVaciasEnCero() {
        save(1, 4L, "Express", "2026-12-02T09:10:00Z", "ENTREGADO", "2026-12-02T11:10:00Z");
        save(2, 4L, "Express", "2026-12-02T09:50:00Z", "EN_TRANSITO", null);
        save(3, null, null, "2026-12-02T14:05:00Z", "CREADO", null);

        KpiResponse kpis = service.kpis(ReportRange.LAST_24H);

        assertThat(kpis.range()).isEqualTo("last24h");
        assertThat(kpis.from()).isEqualTo(Instant.parse("2026-12-01T15:00:00Z"));
        assertThat(kpis.to()).isEqualTo(NOW);
        assertThat(kpis.shipmentsPerHour()).hasSize(24);
        assertThat(kpis.shipmentsPerHour().get(0).hour()).isEqualTo(Instant.parse("2026-12-01T15:00:00Z"));
        assertThat(kpis.shipmentsPerHour().get(23).hour()).isEqualTo(Instant.parse("2026-12-02T14:00:00Z"));
        assertThat(kpis.shipmentsPerHour()).filteredOn(h -> h.hour().equals(Instant.parse("2026-12-02T09:00:00Z")))
                .singleElement().extracting(KpiResponse.HourCount::count).isEqualTo(2L);
        assertThat(kpis.shipmentsPerHour().get(23).count()).isEqualTo(1);
        assertThat(kpis.shipmentsPerHour().stream().mapToLong(KpiResponse.HourCount::count).sum()).isEqualTo(3);
        assertThat(kpis.totalShipments()).isEqualTo(3);
        assertThat(kpis.averageLeadTimeSeconds()).isEqualTo(7200.0);
        assertThat(kpis.activeByStatus()).containsExactly(
                java.util.Map.entry("CREADO", 1L), java.util.Map.entry("ACEPTADO", 0L),
                java.util.Map.entry("EN_TRANSITO", 1L), java.util.Map.entry("FALLIDO", 0L));
    }

    @Test
    void sinEntregasElPromedioEsNullYLosRangosLargosTienenTodasLasHoras() {
        KpiResponse week = service.kpis(ReportRange.LAST_7D);
        KpiResponse month = service.kpis(ReportRange.LAST_30D);

        assertThat(week.averageLeadTimeSeconds()).isNull();
        assertThat(week.shipmentsPerHour()).hasSize(24 * 7);
        assertThat(month.shipmentsPerHour()).hasSize(24 * 30);
        assertThat(month.totalShipments()).isZero();
    }

    @Test
    void topServicesAgrupaPorServiceIdYExcluyeLosEnviosSinServicio() {
        save(1, 4L, "Express", "2026-12-01T09:10:00Z", "ENTREGADO", null);
        save(2, 4L, "Express", "2026-12-02T09:10:00Z", "CREADO", null);
        save(3, 7L, "Nocturno", "2026-12-02T10:10:00Z", "CREADO", null);
        save(4, 8L, "Viejo", "2026-11-01T10:10:00Z", "CREADO", null);   // fuera de last7d
        save(5, null, null, "2026-12-02T11:10:00Z", "CREADO", null);    // envio antiguo sin servicio
        save(6, null, null, "2026-12-02T11:20:00Z", "CREADO", null);

        TopServicesResponse top = service.topServices(ReportRange.LAST_7D, 5);

        assertThat(top.range()).isEqualTo("last7d");
        assertThat(top.services()).containsExactly(
                new TopServicesResponse.ServiceUsage(4L, "Express", 2),
                new TopServicesResponse.ServiceUsage(7L, "Nocturno", 1));
    }

    @Test
    void rangoInvalidoLanzaExcepcionConLosValoresPermitidos() {
        assertThatThrownBy(() -> ReportRange.parse("last3h"))
                .isInstanceOf(InvalidRangeException.class)
                .hasMessage("Rango invalido 'last3h'. Valores permitidos: last24h, last7d, last30d");
        assertThat(ReportRange.parse(" LAST7D ")).isEqualTo(ReportRange.LAST_7D);
    }

    private void save(long id, Long serviceId, String serviceName, String createdAt, String status, String deliveredAt) {
        ShipmentFact fact = ShipmentFact.builder().shipmentId(id).serviceId(serviceId).serviceName(serviceName)
                .createdAt(Instant.parse(createdAt)).currentStatus(status).lastStatusAt(Instant.parse(createdAt))
                .deliveredAt(deliveredAt != null ? Instant.parse(deliveredAt) : null).build();
        fact.recomputeLeadTime();
        repository.save(fact);
    }

}
