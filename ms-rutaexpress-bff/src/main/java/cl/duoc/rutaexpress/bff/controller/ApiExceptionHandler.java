package cl.duoc.rutaexpress.bff.controller;

import cl.duoc.rutaexpress.bff.service.ProxyErrors;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Metodo HTTP no soportado (ej. POST /api/audit/events, que es de solo
 * lectura) -> 405 con header Allow y el mismo formato JSON de los demas
 * errores del BFF. Se resuelve aqui y no en /error: el forward a /error pasa
 * de nuevo por Spring Security y podria terminar como 401.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<String> methodNotAllowed(HttpRequestMethodNotSupportedException ex) {
        ResponseEntity<String> error = ProxyErrors.error(HttpStatus.METHOD_NOT_ALLOWED,
                "Metodo " + ex.getMethod() + " no permitido en este recurso");
        HttpHeaders headers = new HttpHeaders();
        headers.putAll(error.getHeaders());
        if (ex.getSupportedHttpMethods() != null) {
            headers.setAllow(ex.getSupportedHttpMethods());
        }
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).headers(headers).body(error.getBody());
    }

}
