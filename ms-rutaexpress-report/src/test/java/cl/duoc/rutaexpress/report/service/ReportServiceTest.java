package cl.duoc.rutaexpress.report.service;

import cl.duoc.rutaexpress.report.entity.ShipmentFact;
import cl.duoc.rutaexpress.report.repository.ProcessedEventRepository;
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

import static cl.duoc.rutaexpress.report.support.TestEvents.changed;
import static cl.duoc.rutaexpress.report.support.TestEvents.created;
import static org.assertj.core.api.Assertions.assertThat;

/** ReportService contra la base real (H2): crea, actualiza, idempotencia, desorden, lead time y servicio. */
@DataJpaTest
@Import({ReportService.class, ReportServiceTest.FixedClock.class})
class ReportServiceTest {

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-02T23:00:00Z"), ZoneOffset.UTC);
        }
    }

    @Autowired
    private ReportService service;

    @Autowired
    private ShipmentFactRepository facts;

    @Autowired
    private ProcessedEventRepository processed;

    @Test
    void laCreacionCreaElHechoConServicioYEstadoInicial() {
        assertThat(service.apply(created("e1", 10, 4L, "Express Terrestre", "2026-12-02T10:00:00Z")))
                .isEqualTo(ReportService.Result.APPLIED);

        ShipmentFact fact = facts.findById(10L).orElseThrow();
        assertThat(fact.getCreatedAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
        assertThat(fact.getCurrentStatus()).isEqualTo("CREADO");
        assertThat(fact.getLastStatusAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
        assertThat(fact.getServiceId()).isEqualTo(4L);
        assertThat(fact.getServiceName()).isEqualTo("Express Terrestre");
        assertThat(fact.getDeliveredAt()).isNull();
        assertThat(fact.getLeadTimeSeconds()).isNull();
        assertThat(processed.existsById("e1")).isTrue();
    }

    @Test
    void losCambiosDeEstadoActualizanYLaEntregaCalculaElLeadTime() {
        service.apply(created("e1", 10, 4L, "2026-12-02T10:00:00Z"));
        service.apply(changed("e2", 10, "CREADO", "ACEPTADO", "2026-12-02T10:30:00Z"));
        service.apply(changed("e3", 10, "ACEPTADO", "EN_TRANSITO", "2026-12-02T11:00:00Z"));
        service.apply(changed("e4", 10, "EN_TRANSITO", "ENTREGADO", "2026-12-02T12:15:30Z"));

        ShipmentFact fact = facts.findById(10L).orElseThrow();
        assertThat(fact.getCurrentStatus()).isEqualTo("ENTREGADO");
        assertThat(fact.getDeliveredAt()).isEqualTo(Instant.parse("2026-12-02T12:15:30Z"));
        assertThat(fact.getLeadTimeSeconds()).isEqualTo(2 * 3600 + 15 * 60 + 30);
    }

    @Test
    void unEventoYaProcesadoSeIgnora() {
        service.apply(created("e1", 10, 4L, "2026-12-02T10:00:00Z"));
        service.apply(changed("e2", 10, "CREADO", "ACEPTADO", "2026-12-02T10:30:00Z"));

        // Reentrega del mismo eventId (ej. tras un rebalanceo): no cambia nada
        assertThat(service.apply(changed("e2", 10, "CREADO", "ACEPTADO", "2026-12-02T10:30:00Z")))
                .isEqualTo(ReportService.Result.DUPLICATE);
        assertThat(processed.count()).isEqualTo(2);
        assertThat(facts.findById(10L).orElseThrow().getCurrentStatus()).isEqualTo("ACEPTADO");
    }

    @Test
    void unCambioQueLlegaAntesQueLaCreacionCreaLaFilaYLuegoSeCompleta() {
        service.apply(changed("e2", 11, "CREADO", "ACEPTADO", "2026-12-02T10:30:00Z"));

        ShipmentFact parcial = facts.findById(11L).orElseThrow();
        assertThat(parcial.getCreatedAt()).isNull();
        assertThat(parcial.getCurrentStatus()).isEqualTo("ACEPTADO");

        service.apply(created("e1", 11, 4L, "2026-12-02T10:00:00Z"));

        ShipmentFact fact = facts.findById(11L).orElseThrow();
        assertThat(fact.getCreatedAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
        assertThat(fact.getCurrentStatus()).as("la creacion (mas antigua) no pisa ACEPTADO").isEqualTo("ACEPTADO");
        assertThat(fact.getLastStatusAt()).isEqualTo(Instant.parse("2026-12-02T10:30:00Z"));
        assertThat(fact.getServiceId()).as("el servicio llega con SHIPMENT_CREATED").isEqualTo(4L);
        assertThat(fact.getServiceName()).isEqualTo("Servicio 4");
    }

    @Test
    void unEventoViejoNoPisaUnEstadoMasReciente() {
        service.apply(created("e1", 12, null, "2026-12-02T10:00:00Z"));
        service.apply(changed("e3", 12, "ACEPTADO", "EN_TRANSITO", "2026-12-02T11:00:00Z"));
        service.apply(changed("e2", 12, "CREADO", "ACEPTADO", "2026-12-02T10:30:00Z"));   // llega tarde

        ShipmentFact fact = facts.findById(12L).orElseThrow();
        assertThat(fact.getCurrentStatus()).isEqualTo("EN_TRANSITO");
        assertThat(fact.getLastStatusAt()).isEqualTo(Instant.parse("2026-12-02T11:00:00Z"));
        assertThat(processed.existsById("e2")).as("igual queda procesado").isTrue();
    }

    @Test
    void unEventoConElMismoTimestampSiActualizaElEstado() {
        service.apply(created("e1", 13, null, "2026-12-02T10:00:00Z"));
        service.apply(changed("e2", 13, "CREADO", "CANCELADO", "2026-12-02T10:00:00Z"));

        assertThat(facts.findById(13L).orElseThrow().getCurrentStatus()).isEqualTo("CANCELADO");
    }

    @Test
    void laEntregaAntesQueLaCreacionCalculaElLeadTimeAlLlegarLaCreacion() {
        service.apply(changed("e4", 14, "EN_TRANSITO", "ENTREGADO", "2026-12-02T12:00:00Z"));
        assertThat(facts.findById(14L).orElseThrow().getLeadTimeSeconds()).isNull();

        service.apply(created("e1", 14, null, "2026-12-02T09:00:00Z"));

        ShipmentFact fact = facts.findById(14L).orElseThrow();
        assertThat(fact.getLeadTimeSeconds()).isEqualTo(3 * 3600);
        assertThat(fact.getCurrentStatus()).isEqualTo("ENTREGADO");
    }

    @Test
    void unEnvioSinServicioQuedaConServiceIdYNombreNull() {
        service.apply(created("e1", 15, null, null, "2026-12-02T10:00:00Z"));

        ShipmentFact fact = facts.findById(15L).orElseThrow();
        assertThat(fact.getServiceId()).isNull();
        assertThat(fact.getServiceName()).isNull();
    }

    @Test
    void elServicioSoloSeTomaDeLaCreacionNoDeLosCambiosDeEstado() {
        // Un cambio de estado no trae servicio (o trae uno distinto): no debe pisar el de la creacion
        service.apply(created("e1", 16, 4L, "Express Terrestre", "2026-12-02T10:00:00Z"));
        service.apply(cl.duoc.rutaexpress.report.support.TestEvents.event(
                cl.duoc.rutaexpress.report.messaging.kafka.event.EventType.SHIPMENT_STATUS_CHANGED, "e2", 16,
                "ACEPTADO", "CREADO", null, null, "2026-12-02T10:30:00Z"));

        ShipmentFact fact = facts.findById(16L).orElseThrow();
        assertThat(fact.getServiceId()).isEqualTo(4L);
        assertThat(fact.getServiceName()).isEqualTo("Express Terrestre");
    }

}
