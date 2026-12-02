package cl.duoc.rutaexpress.audit.controller;

import cl.duoc.rutaexpress.audit.dto.AuditEntryResponse;
import cl.duoc.rutaexpress.audit.dto.AuditSearchCriteria;
import cl.duoc.rutaexpress.audit.dto.PageResponse;
import cl.duoc.rutaexpress.audit.entity.AuditSource;
import cl.duoc.rutaexpress.audit.exception.ResourceNotFoundException;
import cl.duoc.rutaexpress.audit.service.AuditQueryService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuditController.class)
class AuditControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AuditQueryService queryService;

    @Test
    void buscaConTodosLosFiltrosYPaginacion() throws Exception {
        when(queryService.search(any(), anyInt(), anyInt()))
                .thenReturn(new PageResponse<>(List.of(sample()), 1, 5, 6, 2));

        mockMvc.perform(get("/api/audit/events")
                        .param("actor", "operador@rutaexpress.cl").param("type", "SHIPMENT_STATUS_CHANGED")
                        .param("entityType", "SHIPMENT").param("entityId", "8").param("source", "AUDIT_TIMELINE")
                        .param("from", "2026-12-01T00:00:00Z").param("to", "2026-12-31T23:59:59Z")
                        .param("page", "1").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.totalElements").value(6))
                .andExpect(jsonPath("$.content[0].actor.email").value("operador@rutaexpress.cl"))
                .andExpect(jsonPath("$.content[0].details.after.status").value("ACEPTADO"))
                .andExpect(jsonPath("$.content[0].occurredAt").value("2026-12-02T21:48:19.604Z"));

        ArgumentCaptor<AuditSearchCriteria> criteria = ArgumentCaptor.forClass(AuditSearchCriteria.class);
        verify(queryService).search(criteria.capture(), eq(1), eq(5));
        assertThat(criteria.getValue()).isEqualTo(new AuditSearchCriteria("operador@rutaexpress.cl",
                "SHIPMENT_STATUS_CHANGED", "SHIPMENT", "8", AuditSource.AUDIT_TIMELINE,
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-31T23:59:59Z")));
    }

    @Test
    void sinParametrosUsaPagina0YTamano20() throws Exception {
        when(queryService.search(any(), anyInt(), anyInt())).thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/audit/events")).andExpect(status().isOk());

        verify(queryService).search(new AuditSearchCriteria(null, null, null, null, null, null, null), 0, 20);
    }

    @Test
    void sizeMayorA100Responde400() throws Exception {
        mockMvc.perform(get("/api/audit/events").param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("size maximo es 100"));
        verifyNoInteractions(queryService);
    }

    @Test
    void fechaNoIsoResponde400() throws Exception {
        mockMvc.perform(get("/api/audit/events").param("from", "02-12-2026"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("ISO-8601")));
    }

    @Test
    void detalleDeUnaEntradaY404SiNoExiste() throws Exception {
        when(queryService.findById(1L)).thenReturn(sample());
        when(queryService.findById(99L)).thenThrow(new ResourceNotFoundException("Entrada de auditoria no encontrada con id: 99"));

        mockMvc.perform(get("/api/audit/events/1")).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(1));
        mockMvc.perform(get("/api/audit/events/99")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void timelineDelEnvio() throws Exception {
        when(queryService.shipmentTimeline(8L)).thenReturn(List.of(sample()));

        mockMvc.perform(get("/api/audit/shipments/8/timeline"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].entityId").value("8"));
    }

    @Test
    void cualquierEscrituraResponde405() throws Exception {
        mockMvc.perform(post("/api/audit/events")).andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", containsString("GET")))
                .andExpect(jsonPath("$.status").value(405));
        mockMvc.perform(put("/api/audit/events/1")).andExpect(status().isMethodNotAllowed());
        mockMvc.perform(patch("/api/audit/events/1")).andExpect(status().isMethodNotAllowed());
        mockMvc.perform(delete("/api/audit/events/1")).andExpect(status().isMethodNotAllowed());
        mockMvc.perform(post("/api/audit/shipments/8/timeline")).andExpect(status().isMethodNotAllowed());
        verifyNoInteractions(queryService);
    }

    private static AuditEntryResponse sample() {
        return new AuditEntryResponse(1L, AuditSource.AUDIT_TIMELINE, "evt-1", "SHIPMENT_STATUS_CHANGED", "SHIPMENT",
                "8", "STATUS_CHANGE", new AuditEntryResponse.Actor("u-123", "operador@rutaexpress.cl", "Operador"),
                new AuditEntryResponse.Origin("190.5.10.20", "ms-rutaexpress-shipments"),
                "{\"before\":{\"status\":\"CREADO\"},\"after\":{\"status\":\"ACEPTADO\"}}",
                Instant.parse("2026-12-02T21:48:19.604Z"), Instant.parse("2026-12-02T21:48:20Z"));
    }

}
