package cl.duoc.rutaexpress.catalog.service;

import cl.duoc.rutaexpress.catalog.dto.ServiceRequestDTO;
import cl.duoc.rutaexpress.catalog.entity.Service;
import cl.duoc.rutaexpress.catalog.messaging.kafka.producer.CatalogAuditPublisher;
import cl.duoc.rutaexpress.catalog.repository.ServiceRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** El catalogo audita alta, modificacion y baja; Kafka nunca rompe la operacion. */
@SuppressWarnings("unchecked")
class CatalogServiceAuditTest {

    private final ServiceRepository repository = mock(ServiceRepository.class);
    private final CatalogAuditPublisher auditPublisher = mock(CatalogAuditPublisher.class);
    private final CatalogService catalogService = new CatalogService(repository, auditPublisher);

    @Test
    void altaModificacionYBajaSeAuditan() {
        Service existing = service();
        when(repository.save(any(Service.class))).thenAnswer(inv -> inv.getArgument(0));
        when(repository.findById(4L)).thenReturn(Optional.of(existing));

        catalogService.create(request(new BigDecimal("1000")));
        catalogService.update(4L, request(new BigDecimal("1200")));
        catalogService.delete(4L);

        verify(auditPublisher).serviceCreated(any(Service.class));
        verify(auditPublisher).serviceDeleted(existing);
        // El "antes" se toma ANTES de modificar la entidad (que se modifica en el lugar)
        ArgumentCaptor<Map<String, Object>> before = ArgumentCaptor.forClass(Map.class);
        verify(auditPublisher).serviceUpdated(before.capture(), any(Service.class));
        assertThat(before.getValue()).containsEntry("baseRate", "1000");
        assertThat(existing.getTarifaBase()).isEqualByComparingTo("1200");
    }

    @Test
    void unFalloDeKafkaNoRompeLaOperacion() {
        when(repository.save(any(Service.class))).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new IllegalStateException("Kafka caido")).when(auditPublisher).serviceCreated(any(Service.class));

        assertThatCode(() -> catalogService.create(request(new BigDecimal("1000")))).doesNotThrowAnyException();
    }

    private static ServiceRequestDTO request(BigDecimal baseRate) {
        return new ServiceRequestDTO("Express", "TERRESTRE", baseRate, 100, 50);
    }

    private static Service service() {
        return Service.builder().id(4L).nombre("Express").tipo("TERRESTRE").tarifaBase(new BigDecimal("1000"))
                .capacidadTotal(100).capacidadDisponible(50).build();
    }

}
