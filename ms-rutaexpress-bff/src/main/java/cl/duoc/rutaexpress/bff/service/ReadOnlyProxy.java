package cl.duoc.rutaexpress.bff.service;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;

/**
 * Proxy de solo lectura: reenvia un GET con la MISMA ruta y query string al
 * microservicio (ej. /api/audit/events?type=X -> audit:8087/api/audit/events?type=X).
 *
 * Mismo patron de errores que los demas proxies: los 4xx/5xx del servicio se
 * devuelven tal cual y, si el servicio no responde, 503 con mensaje claro.
 * Se usa para audit y report (beans en WebClientConfig).
 */
public class ReadOnlyProxy {

    private final WebClient webClient;
    private final String baseUrl;
    private final String serviceLabel;

    public ReadOnlyProxy(WebClient webClient, String baseUrl, String serviceLabel) {
        this.webClient = webClient;
        this.baseUrl = baseUrl;
        this.serviceLabel = serviceLabel;
    }

    public ResponseEntity<String> forwardGet(HttpServletRequest request) {
        URI target;
        try {
            // getRequestURI y getQueryString ya vienen codificados: build(true) evita codificarlos dos veces
            target = UriComponentsBuilder.fromUriString(baseUrl)
                    .path(request.getRequestURI())
                    .query(request.getQueryString())
                    .build(true)
                    .toUri();
        } catch (IllegalArgumentException ex) {
            return ProxyErrors.error(HttpStatus.BAD_REQUEST, "La URL contiene caracteres invalidos");
        }

        try {
            return webClient.get().uri(target).retrieve().toEntity(String.class).block();
        } catch (WebClientResponseException ex) {
            return ResponseEntity.status(ex.getStatusCode())
                    .headers(ex.getHeaders())
                    .body(ex.getResponseBodyAsString());
        } catch (WebClientRequestException ex) {
            return ProxyErrors.serviceUnavailable(serviceLabel);
        }
    }

}
