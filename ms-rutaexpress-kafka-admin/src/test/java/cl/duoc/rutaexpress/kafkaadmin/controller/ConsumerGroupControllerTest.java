package cl.duoc.rutaexpress.kafkaadmin.controller;

import cl.duoc.rutaexpress.kafkaadmin.dto.ConsumerGroupLagResponse;
import cl.duoc.rutaexpress.kafkaadmin.dto.PartitionLagResponse;
import cl.duoc.rutaexpress.kafkaadmin.exception.ResourceNotFoundException;
import cl.duoc.rutaexpress.kafkaadmin.service.ConsumerGroupService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** El calculo del lag se prueba en ConsumerGroupServiceTest; aqui, el contrato HTTP. */
@WebMvcTest(ConsumerGroupController.class)
class ConsumerGroupControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ConsumerGroupService consumerGroupService;

    @Test
    void getGroupLagResponde404SiElGrupoNoExiste() throws Exception {
        when(consumerGroupService.getGroupLag("no-existe"))
                .thenThrow(new ResourceNotFoundException("El consumer group 'no-existe' no existe"));

        mockMvc.perform(get("/consumer-groups/no-existe"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("El consumer group 'no-existe' no existe"));
    }

    @Test
    void getGroupLagDevuelveLagPorParticionYTotal() throws Exception {
        when(consumerGroupService.getGroupLag("notifications-shipment-analytics"))
                .thenReturn(new ConsumerGroupLagResponse("notifications-shipment-analytics", "Stable", 8, List.of(
                        new PartitionLagResponse("shipment-events", 0, 10, 15, 5),
                        new PartitionLagResponse("shipment-events", 1, 20, 20, 0),
                        new PartitionLagResponse("shipment-events", 2, 7, 10, 3))));

        mockMvc.perform(get("/consumer-groups/notifications-shipment-analytics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").value("notifications-shipment-analytics"))
                .andExpect(jsonPath("$.state").value("Stable"))
                .andExpect(jsonPath("$.totalLag").value(8))
                .andExpect(jsonPath("$.partitions.length()").value(3))
                .andExpect(jsonPath("$.partitions[0].partition").value(0))
                .andExpect(jsonPath("$.partitions[0].currentOffset").value(10))
                .andExpect(jsonPath("$.partitions[0].endOffset").value(15))
                .andExpect(jsonPath("$.partitions[0].lag").value(5))
                .andExpect(jsonPath("$.partitions[2].lag").value(3));
    }

}
