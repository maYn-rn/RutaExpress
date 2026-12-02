package cl.duoc.rutaexpress.bff.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.reactive.function.client.WebClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Si el microservicio destino no responde (puerto cerrado), el BFF debe
 * devolver 503 con cuerpo JSON en lugar de propagar un 500 generico.
 */
class ProxyServiceUnavailableTest {

    // Puerto 1: no hay nada escuchando, la conexion es rechazada de inmediato.
    private final WebClient unreachable = WebClient.builder().baseUrl("http://127.0.0.1:1").build();

    @Test
    void catalogReturns503WhenServiceIsDown() {
        ResponseEntity<String> response = new CatalogProxyService(unreachable).getAllServices();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).contains("\"status\":503").contains("catalogo");
    }

    @Test
    void shipmentsReturns503WhenServiceIsDown() {
        ResponseEntity<String> response = new ShipmentProxyService(unreachable).getAllShipments();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).contains("\"status\":503").contains("envios");
    }

    @Test
    void auditAndReportReturn503WhenServiceIsDown() {
        org.springframework.mock.web.MockHttpServletRequest request =
                new org.springframework.mock.web.MockHttpServletRequest("GET", "/api/audit/events");
        request.setQueryString("type=SHIPMENT_CREATED&size=5");

        ResponseEntity<String> audit = new ReadOnlyProxy(WebClient.create(), "http://127.0.0.1:1", "de auditoria")
                .forwardGet(request);
        ResponseEntity<String> report = new ReadOnlyProxy(WebClient.create(), "http://127.0.0.1:1", "de reportes")
                .forwardGet(new org.springframework.mock.web.MockHttpServletRequest("GET", "/api/report/kpis"));

        assertThat(audit.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(audit.getBody()).contains("\"status\":503").contains("El servicio de auditoria no esta disponible");
        assertThat(report.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(report.getBody()).contains("reportes");
    }

}
