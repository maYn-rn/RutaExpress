package cl.duoc.rutaexpress.kafkaadmin.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.errors.GroupNotEmptyException;
import org.apache.kafka.common.errors.InvalidConfigurationException;
import org.apache.kafka.common.errors.InvalidPartitionsException;
import org.apache.kafka.common.errors.InvalidReplicationFactorException;
import org.apache.kafka.common.errors.InvalidTopicException;
import org.apache.kafka.common.errors.PolicyViolationException;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Traduce los errores a respuestas JSON claras:
 * 400 datos invalidos (o rechazados por Kafka), 404 recurso inexistente,
 * 409 conflicto con lo que ya existe en el cluster, 503 si Kafka no responde
 * y 502 si Kafka devuelve otro error.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidBody(MethodArgumentNotValidException ex,
                                                                 HttpServletRequest request) {
        List<String> errors = ex.getBindingResult().getAllErrors().stream()
                .map(error -> error.getDefaultMessage())
                .toList();
        return build(HttpStatus.BAD_REQUEST, "Datos invalidos", errors, request);
    }

    @ExceptionHandler({ConstraintViolationException.class, HandlerMethodValidationException.class})
    public ResponseEntity<Map<String, Object>> handleInvalidPath(Exception ex, HttpServletRequest request) {
        List<String> errors = ex instanceof ConstraintViolationException cve
                ? cve.getConstraintViolations().stream().map(v -> v.getMessage()).toList()
                : ((HandlerMethodValidationException) ex).getAllErrors().stream()
                        .map(error -> error.getDefaultMessage()).toList();
        return build(HttpStatus.BAD_REQUEST, "Parametros invalidos", errors, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleUnreadable(HttpMessageNotReadableException ex,
                                                                HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, "JSON invalido o con tipos de datos incorrectos", List.of(), request);
    }

    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidRequest(InvalidRequestException ex,
                                                                    HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage(), List.of(), request);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), List.of(), request);
    }

    @ExceptionHandler(ResourceConflictException.class)
    public ResponseEntity<Map<String, Object>> handleConflict(ResourceConflictException ex, HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, ex.getMessage(), List.of(), request);
    }

    /** Respaldo: Kafka rechaza borrar un grupo con miembros activos. */
    @ExceptionHandler(GroupNotEmptyException.class)
    public ResponseEntity<Map<String, Object>> handleGroupNotEmpty(GroupNotEmptyException ex,
                                                                   HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, "El consumer group tiene consumidores activos: " + ex.getMessage(),
                List.of(), request);
    }

    /** Por ejemplo, factor de replicacion mayor a la cantidad de brokers o un config invalido. */
    @ExceptionHandler({InvalidReplicationFactorException.class, InvalidPartitionsException.class,
            InvalidConfigurationException.class, InvalidTopicException.class, PolicyViolationException.class})
    public ResponseEntity<Map<String, Object>> handleKafkaRejected(KafkaException ex, HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, "Kafka rechazo la operacion: " + ex.getMessage(), List.of(), request);
    }

    @ExceptionHandler(UnknownTopicOrPartitionException.class)
    public ResponseEntity<Map<String, Object>> handleUnknownTopic(UnknownTopicOrPartitionException ex,
                                                                  HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, "El topico o la particion no existe", List.of(), request);
    }

    @ExceptionHandler({TimeoutException.class, KafkaUnavailableException.class})
    public ResponseEntity<Map<String, Object>> handleBrokerDown(Exception ex, HttpServletRequest request) {
        return build(HttpStatus.SERVICE_UNAVAILABLE, "Kafka no esta disponible", List.of(), request);
    }

    @ExceptionHandler(KafkaException.class)
    public ResponseEntity<Map<String, Object>> handleKafkaError(KafkaException ex, HttpServletRequest request) {
        return build(HttpStatus.BAD_GATEWAY, "Error de Kafka: " + ex.getMessage(), List.of(), request);
    }

    private ResponseEntity<Map<String, Object>> build(HttpStatus status, String message, List<String> errors,
                                                      HttpServletRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", message);
        if (!errors.isEmpty()) {
            body.put("errors", errors);
        }
        body.put("path", request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }

}
