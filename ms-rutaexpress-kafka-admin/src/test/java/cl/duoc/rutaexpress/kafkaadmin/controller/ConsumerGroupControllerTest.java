package cl.duoc.rutaexpress.kafkaadmin.controller;

import cl.duoc.rutaexpress.kafkaadmin.dto.ConsumerGroupLagResponse;
import cl.duoc.rutaexpress.kafkaadmin.dto.PartitionLagResponse;
import cl.duoc.rutaexpress.kafkaadmin.dto.ResetOffsetsRequest;
import cl.duoc.rutaexpress.kafkaadmin.dto.ResetOffsetsResponse;
import cl.duoc.rutaexpress.kafkaadmin.exception.ResourceConflictException;
import cl.duoc.rutaexpress.kafkaadmin.exception.ResourceNotFoundException;
import cl.duoc.rutaexpress.kafkaadmin.service.ConsumerGroupService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
        when(consumerGroupService.getGroupLag("report-service"))
                .thenReturn(new ConsumerGroupLagResponse("report-service", "Stable", 8, List.of(
                        new PartitionLagResponse("shipments.events", 0, 10, 15, 5),
                        new PartitionLagResponse("shipments.events", 1, 20, 20, 0),
                        new PartitionLagResponse("shipments.events", 2, 7, 10, 3))));

        mockMvc.perform(get("/consumer-groups/report-service"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").value("report-service"))
                .andExpect(jsonPath("$.state").value("Stable"))
                .andExpect(jsonPath("$.totalLag").value(8))
                .andExpect(jsonPath("$.partitions.length()").value(3))
                .andExpect(jsonPath("$.partitions[0].partition").value(0))
                .andExpect(jsonPath("$.partitions[0].currentOffset").value(10))
                .andExpect(jsonPath("$.partitions[0].endOffset").value(15))
                .andExpect(jsonPath("$.partitions[0].lag").value(5))
                .andExpect(jsonPath("$.partitions[2].lag").value(3));
    }

    // ---------------------------------------------------------- DELETE

    @Test
    void deleteGroupResponde204SiElGrupoEstaVacio() throws Exception {
        mockMvc.perform(delete("/consumer-groups/shipments-report"))
                .andExpect(status().isNoContent());

        verify(consumerGroupService).deleteGroup("shipments-report");
    }

    @Test
    void deleteGroupResponde409ConMensajeClaroSiTieneConsumidores() throws Exception {
        doThrow(new ResourceConflictException("No se puede eliminar el consumer group 'shipments-report': "
                + "no esta vacio (estado Stable). Deten sus consumidores y vuelve a intentarlo."))
                .when(consumerGroupService).deleteGroup("shipments-report");

        mockMvc.perform(delete("/consumer-groups/shipments-report"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("no esta vacio")));
    }

    // --------------------------------------------------- RESET OFFSETS

    @Test
    void resetOffsetsAceptaToEnMinusculasYDevuelveLosOffsetsNuevos() throws Exception {
        when(consumerGroupService.resetOffsets(eq("shipments-report"), any(ResetOffsetsRequest.class)))
                .thenReturn(new ResetOffsetsResponse("shipments-report", "shipments.events",
                        ResetOffsetsRequest.Target.EARLIEST, List.of(
                        new ResetOffsetsResponse.PartitionOffset(0, 0),
                        new ResetOffsetsResponse.PartitionOffset(1, 0))));

        mockMvc.perform(post("/consumer-groups/shipments-report/reset-offsets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"topic\":\"shipments.events\",\"to\":\"earliest\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.to").value("earliest"))
                .andExpect(jsonPath("$.partitions.length()").value(2));

        ArgumentCaptor<ResetOffsetsRequest> captor = ArgumentCaptor.forClass(ResetOffsetsRequest.class);
        verify(consumerGroupService).resetOffsets(eq("shipments-report"), captor.capture());
        assertThat(captor.getValue().to()).isEqualTo(ResetOffsetsRequest.Target.EARLIEST);
        assertThat(captor.getValue().topic()).isEqualTo("shipments.events");
    }

    @Test
    void resetOffsetsResponde409SiElGrupoNoEstaVacio() throws Exception {
        when(consumerGroupService.resetOffsets(eq("shipments-report"), any(ResetOffsetsRequest.class)))
                .thenThrow(new ResourceConflictException("No se puede reposicionar los offsets de ..."));

        mockMvc.perform(post("/consumer-groups/shipments-report/reset-offsets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"topic\":\"shipments.events\",\"to\":\"latest\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void resetOffsetsResponde400SiToNoEsEarliestNiLatest() throws Exception {
        mockMvc.perform(post("/consumer-groups/shipments-report/reset-offsets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"topic\":\"shipments.events\",\"to\":\"ayer\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(consumerGroupService);
    }

    @Test
    void resetOffsetsResponde400SinTopico() throws Exception {
        mockMvc.perform(post("/consumer-groups/shipments-report/reset-offsets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"to\":\"latest\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]").value("El topico es obligatorio"));

        verifyNoInteractions(consumerGroupService);
    }

}
