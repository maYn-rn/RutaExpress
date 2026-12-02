package cl.duoc.rutaexpress.bff.controller;

import cl.duoc.rutaexpress.bff.service.KafkaAdminProxyService;
import cl.duoc.rutaexpress.bff.service.ReadOnlyProxy;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Matriz de acceso de las APIs de lectura y administracion:
 *
 * |                   | Admin | Auditor | Operador | Cliente | sin token |
 * |-------------------|-------|---------|----------|---------|-----------|
 * | /api/audit/**     | 200   | 200     | 403      | 403     | 401       |
 * | /api/report/**    | 200   | 403     | 403      | 403     | 401       |
 * | /api/admin/kafka  | 200   | 403     | 403      | 403     | 401       |
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuditReportKafkaSecurityTest {

    private static final SimpleGrantedAuthority SCOPE = new SimpleGrantedAuthority("SCOPE_access_as_user");
    private static final SimpleGrantedAuthority ADMIN = new SimpleGrantedAuthority("ROLE_Admin");
    private static final SimpleGrantedAuthority AUDITOR = new SimpleGrantedAuthority("ROLE_Auditor");
    private static final SimpleGrantedAuthority OPERADOR = new SimpleGrantedAuthority("ROLE_Operador");
    private static final SimpleGrantedAuthority CLIENTE = new SimpleGrantedAuthority("ROLE_Cliente");

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private JwtDecoder jwtDecoder;

    @MockBean(name = "auditProxy")
    private ReadOnlyProxy auditProxy;

    @MockBean(name = "reportProxy")
    private ReadOnlyProxy reportProxy;

    @MockBean
    private KafkaAdminProxyService kafkaAdminProxyService;

    // ------------------------------------------------------------ /api/audit

    @Test
    void adminVeLaAuditoria() throws Exception {
        when(auditProxy.forwardGet(any())).thenReturn(ResponseEntity.ok("{\"content\":[]}"));

        mockMvc.perform(get("/api/audit/events").param("type", "SHIPMENT_STATUS_CHANGED")
                        .with(jwt().authorities(SCOPE, ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().string("{\"content\":[]}"));
    }

    @Test
    void auditorVeLaAuditoriaYElTimelineDeUnEnvio() throws Exception {
        when(auditProxy.forwardGet(any())).thenReturn(ResponseEntity.ok("[]"));

        mockMvc.perform(get("/api/audit/events").with(jwt().authorities(SCOPE, AUDITOR)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/audit/shipments/9/timeline").with(jwt().authorities(SCOPE, AUDITOR)))
                .andExpect(status().isOk());
    }

    @Test
    void operadorYClienteNoVenLaAuditoria() throws Exception {
        mockMvc.perform(get("/api/audit/events").with(jwt().authorities(SCOPE, OPERADOR)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/audit/events").with(jwt().authorities(SCOPE, CLIENTE)))
                .andExpect(status().isForbidden());
        verifyNoInteractions(auditProxy);
    }

    @Test
    void auditoriaSinTokenResponde401() throws Exception {
        mockMvc.perform(get("/api/audit/events")).andExpect(status().isUnauthorized());
        verifyNoInteractions(auditProxy);
    }

    @Test
    void laAuditoriaEsSoloLectura405() throws Exception {
        mockMvc.perform(post("/api/audit/events").with(jwt().authorities(SCOPE, ADMIN)))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", containsString("GET")))
                .andExpect(jsonPath("$.status").value(405));
        mockMvc.perform(delete("/api/audit/events/1").with(jwt().authorities(SCOPE, AUDITOR)))
                .andExpect(status().isMethodNotAllowed());
        verifyNoInteractions(auditProxy);
    }

    // ----------------------------------------------------------- /api/report

    @Test
    void soloAdminVeLosReportes() throws Exception {
        when(reportProxy.forwardGet(any())).thenReturn(ResponseEntity.ok("{\"totalShipments\":3}"));

        mockMvc.perform(get("/api/report/kpis").param("range", "last7d").with(jwt().authorities(SCOPE, ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalShipments").value(3));
        verify(reportProxy).forwardGet(any());
    }

    @Test
    void auditorOperadorYClienteNoVenReportes() throws Exception {
        for (SimpleGrantedAuthority role : new SimpleGrantedAuthority[]{AUDITOR, OPERADOR, CLIENTE}) {
            mockMvc.perform(get("/api/report/top-services").with(jwt().authorities(SCOPE, role)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(reportProxy);
    }

    @Test
    void reportesSinTokenResponde401YEscrituraResponde405() throws Exception {
        mockMvc.perform(get("/api/report/kpis")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/report/kpis").with(jwt().authorities(SCOPE, ADMIN)))
                .andExpect(status().isMethodNotAllowed());
        verifyNoInteractions(reportProxy);
    }

    // ------------------------------------------------------ /api/admin/kafka

    @Test
    void soloAdminAdministraKafka() throws Exception {
        when(kafkaAdminProxyService.listTopics()).thenReturn(ResponseEntity.ok("[]"));

        mockMvc.perform(get("/api/admin/kafka/topics").with(jwt().authorities(SCOPE, ADMIN)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/kafka/topics").with(jwt().authorities(SCOPE, AUDITOR)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/kafka/topics").with(jwt().authorities(SCOPE, OPERADOR)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/kafka/topics")).andExpect(status().isUnauthorized());
    }

    @Test
    void laAnaliticaAntiguaYaNoExiste() throws Exception {
        // /api/analytics se retiro junto con la analitica Kafka de notifications
        mockMvc.perform(get("/api/analytics/shipments").with(jwt().authorities(SCOPE, ADMIN)))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus())
                        .isIn(404, 405));
    }

}
