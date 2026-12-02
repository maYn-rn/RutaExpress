package cl.duoc.rutaexpress.report.controller;

import cl.duoc.rutaexpress.report.dto.KpiResponse;
import cl.duoc.rutaexpress.report.dto.TopServicesResponse;
import cl.duoc.rutaexpress.report.service.ReportQueryService;
import cl.duoc.rutaexpress.report.service.ReportRange;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ReportController.class)
class ReportControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ReportQueryService queryService;

    @Test
    void kpisPorDefectoUsaLast24h() throws Exception {
        when(queryService.kpis(any())).thenReturn(sampleKpis("last24h"));

        mockMvc.perform(get("/api/report/kpis"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.range").value("last24h"))
                .andExpect(jsonPath("$.shipmentsPerHour[0].hour").value("2026-12-02T13:00:00Z"))
                .andExpect(jsonPath("$.shipmentsPerHour[1].count").value(2))
                .andExpect(jsonPath("$.averageLeadTimeSeconds").value(7200.0))
                .andExpect(jsonPath("$.activeByStatus.EN_TRANSITO").value(1))
                .andExpect(jsonPath("$.totalShipments").value(3));
        verify(queryService).kpis(ReportRange.LAST_24H);
    }

    @Test
    void kpisAceptaLast7dYLast30d() throws Exception {
        when(queryService.kpis(any())).thenReturn(sampleKpis("last7d"));

        mockMvc.perform(get("/api/report/kpis").param("range", "last7d")).andExpect(status().isOk());
        mockMvc.perform(get("/api/report/kpis").param("range", "last30d")).andExpect(status().isOk());

        verify(queryService).kpis(ReportRange.LAST_7D);
        verify(queryService).kpis(ReportRange.LAST_30D);
    }

    @Test
    void rangoInvalidoResponde400ConMensajeClaro() throws Exception {
        mockMvc.perform(get("/api/report/kpis").param("range", "ayer"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Rango invalido 'ayer'. Valores permitidos: last24h, last7d, last30d"));
        mockMvc.perform(get("/api/report/top-services").param("range", "1y"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(queryService);
    }

    @Test
    void topServicesPorDefectoLast7dYLimite5() throws Exception {
        when(queryService.topServices(any(), anyInt())).thenReturn(new TopServicesResponse("last7d",
                Instant.parse("2026-11-26T15:00:00Z"), Instant.parse("2026-12-02T14:37:00Z"),
                List.of(new TopServicesResponse.ServiceUsage(4L, "Express", 2))));

        mockMvc.perform(get("/api/report/top-services"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.services[0].serviceId").value(4))
                .andExpect(jsonPath("$.services[0].serviceName").value("Express"))
                .andExpect(jsonPath("$.services[0].count").value(2));
        verify(queryService).topServices(ReportRange.LAST_7D, 5);
    }

    @Test
    void limitFueraDeRangoResponde400() throws Exception {
        mockMvc.perform(get("/api/report/top-services").param("limit", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("limit debe ser >= 1"));
        mockMvc.perform(get("/api/report/top-services").param("limit", "51"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(queryService);
    }

    @Test
    void escriturasResponden405() throws Exception {
        mockMvc.perform(post("/api/report/kpis")).andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", containsString("GET")))
                .andExpect(jsonPath("$.status").value(405));
        mockMvc.perform(put("/api/report/kpis")).andExpect(status().isMethodNotAllowed());
        mockMvc.perform(delete("/api/report/top-services")).andExpect(status().isMethodNotAllowed());
        verifyNoInteractions(queryService);
    }

    private static KpiResponse sampleKpis(String range) {
        Map<String, Long> active = new LinkedHashMap<>();
        active.put("CREADO", 1L);
        active.put("ACEPTADO", 0L);
        active.put("EN_TRANSITO", 1L);
        active.put("FALLIDO", 0L);
        return new KpiResponse(range, Instant.parse("2026-12-01T15:00:00Z"), Instant.parse("2026-12-02T14:37:00Z"),
                List.of(new KpiResponse.HourCount(Instant.parse("2026-12-02T13:00:00Z"), 1),
                        new KpiResponse.HourCount(Instant.parse("2026-12-02T14:00:00Z"), 2)),
                7200.0, active, 3);
    }

}
