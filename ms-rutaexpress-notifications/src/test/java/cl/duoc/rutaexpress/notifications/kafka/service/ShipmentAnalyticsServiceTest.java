package cl.duoc.rutaexpress.notifications.kafka.service;

import cl.duoc.rutaexpress.notifications.kafka.stats.ShipmentEventStat;
import cl.duoc.rutaexpress.notifications.kafka.stats.ShipmentEventStatRepository;
import cl.duoc.rutaexpress.notifications.messaging.event.EventEnvelope;
import cl.duoc.rutaexpress.notifications.messaging.event.ShipmentEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ShipmentAnalyticsServiceTest {

    private static final Instant AT = Instant.parse("2026-11-30T15:04:05Z");

    private final ShipmentEventStatRepository repository = mock(ShipmentEventStatRepository.class);
    private final ShipmentAnalyticsService service = new ShipmentAnalyticsService(repository);

    @Test
    void primerEventoDeUnEstadoCreaLaFilaConConteoUno() {
        when(repository.incrementCount("CREADO", AT)).thenReturn(0);   // aun no hay fila
        when(repository.findByStatus("CREADO")).thenReturn(Optional.of(ShipmentEventStat.first("CREADO", AT)));

        long total = service.registerEvent(envelope("CREADO", AT));

        ArgumentCaptor<ShipmentEventStat> saved = ArgumentCaptor.forClass(ShipmentEventStat.class);
        verify(repository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo("CREADO");
        assertThat(saved.getValue().getEventCount()).isEqualTo(1);
        assertThat(saved.getValue().getLastEventAt()).isEqualTo(AT);
        assertThat(total).isEqualTo(1);
    }

    @Test
    void eventosSiguientesIncrementanSinInsertar() {
        ShipmentEventStat existing = ShipmentEventStat.first("ACEPTADO", AT);
        existing.registerEvent(AT);
        existing.registerEvent(AT);                                     // ya van 3 tras el UPDATE
        when(repository.incrementCount("ACEPTADO", AT)).thenReturn(1);
        when(repository.findByStatus("ACEPTADO")).thenReturn(Optional.of(existing));

        long total = service.registerEvent(envelope("ACEPTADO", AT));

        verify(repository).incrementCount("ACEPTADO", AT);
        verify(repository, never()).saveAndFlush(any());
        assertThat(total).isEqualTo(3);
    }

    @Test
    void sinTimestampUsaLaHoraActual() {
        when(repository.incrementCount(eq("ENTREGADO"), any(Instant.class))).thenReturn(1);
        when(repository.findByStatus(anyString())).thenReturn(Optional.empty());
        Instant before = Instant.now();

        service.registerEvent(envelope("ENTREGADO", null));

        ArgumentCaptor<Instant> at = ArgumentCaptor.forClass(Instant.class);
        verify(repository).incrementCount(eq("ENTREGADO"), at.capture());
        assertThat(at.getValue()).isAfterOrEqualTo(before);
    }

    private static EventEnvelope envelope(String estado, Instant timestamp) {
        ShipmentEvent data = new ShipmentEvent(7L, "Santiago", "Valparaiso", new BigDecimal("2.5"),
                "Juan Perez", "juan.perez@example.com", null, estado, null);
        return new EventEnvelope("SHIPMENT_STATUS_CHANGED", "evt-1", timestamp, "trace-1", "shipment-7", data);
    }

}
