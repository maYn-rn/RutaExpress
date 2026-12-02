package cl.duoc.rutaexpress.bff.security;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * De punta a punta: navegador -> BFF (MockMvc) -> microservicio (un servidor
 * HTTP real que captura los headers recibidos). Comprueba que shipments y
 * catalog reciben la identidad del JWT y NUNCA la que intenta enviar el cliente.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ActorHeadersEndToEndTest {

    private static final SimpleGrantedAuthority SCOPE = new SimpleGrantedAuthority("SCOPE_access_as_user");
    private static final SimpleGrantedAuthority ADMIN = new SimpleGrantedAuthority("ROLE_Admin");
    private static final SimpleGrantedAuthority OPERADOR = new SimpleGrantedAuthority("ROLE_Operador");

    private static final AtomicReference<Headers> RECEIVED = new AtomicReference<>();
    private static final HttpServer BACKEND = startBackend();

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private JwtDecoder jwtDecoder;

    @DynamicPropertySource
    static void backendUrls(DynamicPropertyRegistry registry) {
        String url = "http://127.0.0.1:" + BACKEND.getAddress().getPort();
        registry.add("app.services.shipments-url", () -> url);
        registry.add("app.services.catalog-url", () -> url);
    }

    @AfterAll
    static void stopBackend() {
        BACKEND.stop(0);
    }

    @BeforeEach
    void reset() {
        RECEIVED.set(null);
    }

    @Test
    void cambioDeEstadoLlevaLaIdentidadDelJwtAunqueElClienteIntenteFalsificarla() throws Exception {
        mockMvc.perform(put("/api/shipments/9/estado")
                        .with(jwt().jwt(token -> token
                                        .subject("sub-123")
                                        .claim("oid", "oid-aaa-111")
                                        .claim("preferred_username", "ana.admin@rutaexpress.cl")
                                        .claim("roles", List.of("Admin", "Operador")))
                                .authorities(SCOPE, ADMIN))
                        // Intento de suplantacion desde el navegador
                        .header("X-Actor-Id", "hacker")
                        .header("X-Actor-Email", "hacker@evil.com")
                        .header("X-Actor-Role", "Admin")
                        .header("X-Actor-Extra", "x")
                        .header("X-Origin-Ip", "6.6.6.6")
                        .header("X-Forwarded-For", "200.1.2.3, 10.0.0.1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"estado\":\"ACEPTADO\"}"))
                .andExpect(status().isOk());

        Headers headers = RECEIVED.get();
        assertThat(headers.getFirst("X-Actor-Id")).isEqualTo("oid-aaa-111");
        assertThat(headers.getFirst("X-Actor-Email")).isEqualTo("ana.admin@rutaexpress.cl");
        assertThat(headers.getFirst("X-Actor-Role")).as("primer rol de la claim").isEqualTo("Admin");
        assertThat(headers.getFirst("X-Origin-Ip")).as("primer salto de X-Forwarded-For").isEqualTo("200.1.2.3");
        assertThat(headers.get("X-Actor-Email")).hasSize(1);
        assertThat(headers.containsKey("X-Actor-Extra")).isFalse();
        assertThat(headers.values().toString()).doesNotContain("hacker", "6.6.6.6");
    }

    @Test
    void sinOidUsaSubSinPreferredUsernameUsaUpnYSinForwardedForUsaLaIpRemota() throws Exception {
        mockMvc.perform(post("/api/catalog/services")
                        .with(jwt().jwt(token -> token
                                        .subject("sub-456")
                                        .claim("upn", "operador@rutaexpress.cl")
                                        .claim("roles", List.of("Operador")))
                                .authorities(SCOPE, OPERADOR))
                        .with(request -> {
                            request.setRemoteAddr("192.168.1.50");
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON).content("{\"nombre\":\"x\"}"))
                .andExpect(status().isOk());

        Headers headers = RECEIVED.get();
        assertThat(headers.getFirst("X-Actor-Id")).isEqualTo("sub-456");
        assertThat(headers.getFirst("X-Actor-Email")).isEqualTo("operador@rutaexpress.cl");
        assertThat(headers.getFirst("X-Actor-Role")).isEqualTo("Operador");
        assertThat(headers.getFirst("X-Origin-Ip")).isEqualTo("192.168.1.50");
    }

    @Test
    void lasLecturasTambienLlevanElActor() throws Exception {
        mockMvc.perform(get("/api/catalog/services")
                        .with(jwt().jwt(token -> token.subject("s").claim("email", "lector@rutaexpress.cl"))
                                .authorities(SCOPE)))
                .andExpect(status().isOk());

        Headers headers = RECEIVED.get();
        assertThat(headers.getFirst("X-Actor-Email")).as("ultimo recurso: claim email").isEqualTo("lector@rutaexpress.cl");
        assertThat(headers.containsKey("X-Actor-Role")).as("sin roles no se inventa uno").isFalse();
    }

    private static HttpServer startBackend() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                RECEIVED.set(exchange.getRequestHeaders());
                exchange.getRequestBody().readAllBytes();
                byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

}
