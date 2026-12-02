package cl.duoc.rutaexpress.audit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El contexto completo arranca (H2, listeners con auto-startup=false) y los dos
 * listeners quedan registrados con el group id y las factories tipadas.
 */
@SpringBootTest
class MsRutaexpressAuditApplicationTest {

    @Autowired
    private KafkaListenerEndpointRegistry registry;

    @Test
    void registraLosDosListenersEnElGrupoAuditService() {
        assertThat(registry.getListenerContainerIds())
                .containsExactlyInAnyOrder("audit-timeline-listener", "shipments-events-audit-listener");
        registry.getListenerContainers().forEach(container -> {
            assertThat(container.getGroupId()).isEqualTo("audit-service");
            assertThat(container.isRunning()).isFalse();
        });
        assertThat(registry.getListenerContainer("audit-timeline-listener").getContainerProperties().getTopics())
                .containsExactly("audit.timeline");
        assertThat(registry.getListenerContainer("shipments-events-audit-listener").getContainerProperties().getTopics())
                .containsExactly("shipments.events");
    }

}
