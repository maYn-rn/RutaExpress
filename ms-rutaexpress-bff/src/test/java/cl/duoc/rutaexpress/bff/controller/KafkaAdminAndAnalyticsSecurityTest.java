package cl.duoc.rutaexpress.bff.controller;

import cl.duoc.rutaexpress.bff.service.KafkaAdminProxyService;
import cl.duoc.rutaexpress.bff.service.NotificationProxyService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * /api/admin/kafka exige rol Admin (igual que /api/admin/rabbit) y
 * /api/analytics exige Admin u Operador.
 */
@SpringBootTest
@AutoConfigureMockMvc
class KafkaAdminAndAnalyticsSecurityTest {

    private static final SimpleGrantedAuthority SCOPE = new SimpleGrantedAuthority("SCOPE_access_as_user");
    private static final SimpleGrantedAuthority ADMIN = new SimpleGrantedAuthority("ROLE_Admin");
    private static final SimpleGrantedAuthority OPERADOR = new SimpleGrantedAuthority("ROLE_Operador");
    private static final SimpleGrantedAuthority CLIENTE = new SimpleGrantedAuthority("ROLE_Cliente");

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private JwtDecoder jwtDecoder;

    @MockBean
    private KafkaAdminProxyService kafkaAdminProxyService;

    @MockBean
    private NotificationProxyService notificationProxyService;

    @Test
    void kafkaAdminWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/admin/kafka/topics"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(kafkaAdminProxyService);
    }

    @Test
    void operadorCannotAdministerKafka() throws Exception {
        mockMvc.perform(post("/api/admin/kafka/topics")
                        .with(jwt().authorities(SCOPE, OPERADOR))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(kafkaAdminProxyService);
    }

    @Test
    void adminCanCreateTopic() throws Exception {
        when(kafkaAdminProxyService.createTopic(anyString()))
                .thenReturn(ResponseEntity.status(201).body("{\"name\":\"shipment-events\"}"));

        mockMvc.perform(post("/api/admin/kafka/topics")
                        .with(jwt().authorities(SCOPE, ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"shipment-events\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void adminCanReadConsumerGroupLag() throws Exception {
        when(kafkaAdminProxyService.getConsumerGroupLag("notifications-shipment-analytics"))
                .thenReturn(ResponseEntity.ok("{\"totalLag\":0}"));

        mockMvc.perform(get("/api/admin/kafka/consumer-groups/notifications-shipment-analytics")
                        .with(jwt().authorities(SCOPE, ADMIN)))
                .andExpect(status().isOk());
    }

    @Test
    void clienteCannotSeeAnalytics() throws Exception {
        mockMvc.perform(get("/api/analytics/shipments").with(jwt().authorities(SCOPE, CLIENTE)))
                .andExpect(status().isForbidden());
        verifyNoInteractions(notificationProxyService);
    }

    @Test
    void operadorCanSeeShipmentAnalytics() throws Exception {
        when(notificationProxyService.getShipmentAnalytics()).thenReturn(ResponseEntity.ok("[]"));

        mockMvc.perform(get("/api/analytics/shipments").with(jwt().authorities(SCOPE, OPERADOR)))
                .andExpect(status().isOk());
    }

    @Test
    void adminCanSeeCatalogAnalytics() throws Exception {
        when(notificationProxyService.getCatalogAnalytics()).thenReturn(ResponseEntity.ok("[]"));

        mockMvc.perform(get("/api/analytics/catalog").with(jwt().authorities(SCOPE, ADMIN)))
                .andExpect(status().isOk());
    }

}
