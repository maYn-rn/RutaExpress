package cl.duoc.rutaexpress.notifications.kafka.service;

import cl.duoc.rutaexpress.notifications.kafka.event.CatalogEvent;
import cl.duoc.rutaexpress.notifications.kafka.event.CatalogEventEnvelope;
import cl.duoc.rutaexpress.notifications.kafka.stats.CatalogSnapshot;
import cl.duoc.rutaexpress.notifications.kafka.stats.CatalogSnapshotRepository;
import cl.duoc.rutaexpress.notifications.messaging.support.InvalidMessageException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class CatalogSnapshotServiceTest {

    private static final Instant AT = Instant.parse("2026-11-30T15:04:05Z");

    private final CatalogSnapshotRepository repository = mock(CatalogSnapshotRepository.class);
    private final CatalogSnapshotService service = new CatalogSnapshotService(repository);

    @ParameterizedTest
    @ValueSource(strings = {CatalogEventEnvelope.SERVICE_CREATED, CatalogEventEnvelope.SERVICE_UPDATED})
    void createdYUpdatedHacenUpsertDeLaFoto(String type) {
        service.apply(envelope(type));

        ArgumentCaptor<CatalogSnapshot> saved = ArgumentCaptor.forClass(CatalogSnapshot.class);
        verify(repository).save(saved.capture());
        CatalogSnapshot snapshot = saved.getValue();
        assertThat(snapshot.getServiceId()).isEqualTo("5");
        assertThat(snapshot.getNombre()).isEqualTo("Express");
        assertThat(snapshot.getCapacidadDisponible()).isEqualTo(40);
        assertThat(snapshot.getTarifaBase()).isEqualByComparingTo("4990");
        assertThat(snapshot.getLastUpdated()).isEqualTo(AT);
        verify(repository, never()).deleteById(anyString());
    }

    @Test
    void deletedBorraLaFila() {
        service.apply(envelope(CatalogEventEnvelope.SERVICE_DELETED));

        verify(repository).deleteById("5");
        verify(repository, never()).save(any());
    }

    @Test
    void tipoDesconocidoEsMensajeInvalido() {
        assertThatThrownBy(() -> service.apply(envelope("SERVICE_ARCHIVED")))
                .isInstanceOf(InvalidMessageException.class)
                .hasMessageContaining("SERVICE_ARCHIVED");
        verify(repository, never()).save(any());
        verify(repository, never()).deleteById(anyString());
    }

    private static CatalogEventEnvelope envelope(String type) {
        CatalogEvent data = new CatalogEvent(5L, "Express", "EXPRESS", new BigDecimal("4990"), 50, 40);
        return new CatalogEventEnvelope(type, "evt-1", AT, "trace-1", "service-5", data);
    }

}
