package cl.duoc.rutaexpress.kafkaadmin.controller;

import cl.duoc.rutaexpress.kafkaadmin.dto.CreateTopicRequest;
import cl.duoc.rutaexpress.kafkaadmin.dto.TopicSummaryResponse;
import cl.duoc.rutaexpress.kafkaadmin.exception.InvalidRequestException;
import cl.duoc.rutaexpress.kafkaadmin.exception.ResourceConflictException;
import cl.duoc.rutaexpress.kafkaadmin.service.TopicService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TopicController.class)
class TopicControllerTest {

    private static final String CREATE_BODY = """
            {"name":"shipment-events","partitions":3,"replicationFactor":3,
             "retentionMs":2592000000,"cleanupPolicy":"delete"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private TopicService topicService;

    @Test
    void createTopicRespondeCreatedConElResumen() throws Exception {
        when(topicService.createTopic(any(CreateTopicRequest.class)))
                .thenReturn(new TopicSummaryResponse("shipment-events", 3, 3, 2592000000L, "delete"));

        mockMvc.perform(post("/topics").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("shipment-events"))
                .andExpect(jsonPath("$.partitions").value(3))
                .andExpect(jsonPath("$.replicationFactor").value(3))
                .andExpect(jsonPath("$.retentionMs").value(2592000000L))
                .andExpect(jsonPath("$.cleanupPolicy").value("delete"));
    }

    @Test
    void createTopicResponde409SiElTopicoYaExiste() throws Exception {
        when(topicService.createTopic(any(CreateTopicRequest.class)))
                .thenThrow(new ResourceConflictException("El topico 'shipment-events' ya existe"));

        mockMvc.perform(post("/topics").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("El topico 'shipment-events' ya existe"));
    }

    @Test
    void createTopicResponde400SiFaltanCamposYNoLlamaAlServicio() throws Exception {
        mockMvc.perform(post("/topics").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\"}"))
                .andExpect(status().isBadRequest());

        verify(topicService, never()).createTopic(any());
    }

    @Test
    void increasePartitionsResponde400SiElNuevoNumeroNoEsMayor() throws Exception {
        when(topicService.increasePartitions(eq("shipment-events"), anyInt()))
                .thenThrow(new InvalidRequestException("El nuevo valor debe ser mayor a 3"));

        mockMvc.perform(put("/topics/shipment-events/partitions")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"newPartitionCount\":3}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("El nuevo valor debe ser mayor a 3"));
    }

    @Test
    void increasePartitionsRespondeOkConElNuevoTotal() throws Exception {
        when(topicService.increasePartitions("shipment-events", 6))
                .thenReturn(new TopicSummaryResponse("shipment-events", 6, 3, 2592000000L, "delete"));

        mockMvc.perform(put("/topics/shipment-events/partitions")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"newPartitionCount\":6}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.partitions").value(6));
    }

    @Test
    void increasePartitionsResponde400SiElValorEsMenorAUno() throws Exception {
        mockMvc.perform(put("/topics/shipment-events/partitions")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"newPartitionCount\":0}"))
                .andExpect(status().isBadRequest());

        verify(topicService, never()).increasePartitions(anyString(), anyInt());
    }

}
