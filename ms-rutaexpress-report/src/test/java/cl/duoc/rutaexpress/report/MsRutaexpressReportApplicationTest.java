package cl.duoc.rutaexpress.report;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.listener.ContainerProperties;

import static org.assertj.core.api.Assertions.assertThat;

/** El contexto completo arranca (H2, listener con auto-startup=false) con un solo listener en report-service. */
@SpringBootTest
class MsRutaexpressReportApplicationTest {

    @Autowired
    private KafkaListenerEndpointRegistry registry;

    @Test
    void registraUnSoloListenerSobreShipmentsEventsEnElGrupoReportService() {
        assertThat(registry.getListenerContainerIds()).containsExactly("shipments-events-report-listener");
        var container = registry.getListenerContainer("shipments-events-report-listener");
        assertThat(container.getGroupId()).isEqualTo("report-service");
        assertThat(container.getContainerProperties().getTopics()).containsExactly("shipments.events");
        assertThat(container.getContainerProperties().getAckMode()).isEqualTo(ContainerProperties.AckMode.RECORD);
        assertThat(container.isRunning()).isFalse();
    }

}
