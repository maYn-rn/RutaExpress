package cl.duoc.rutaexpress.audit.messaging.kafka.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.Map;

/**
 * "data" de AuditEvent. entityType, entityId y action identifican la entrada;
 * los datos del actor y del origen son opcionales (si faltan se guardan null).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AuditEventData(
        @NotNull(message = "data.entityType es obligatorio") EntityType entityType,
        @NotBlank(message = "data.entityId es obligatorio") String entityId,
        @NotBlank(message = "data.action es obligatorio") String action,
        String actorId,
        String actorEmail,
        String actorRole,
        Origin origin,
        Map<String, Object> details
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Origin(String ip, String userAgent, String service) {
    }

}
