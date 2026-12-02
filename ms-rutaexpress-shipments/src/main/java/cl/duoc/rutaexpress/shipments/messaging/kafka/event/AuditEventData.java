package cl.duoc.rutaexpress.shipments.messaging.kafka.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.Map;

/**
 * Datos de auditoria ("data" de AuditEvent).
 *
 * @param entityType SHIPMENT o SERVICE
 * @param entityId   id de la entidad afectada
 * @param action     CREATE, UPDATE, DELETE o STATUS_CHANGE
 * @param actorId    usuario que hizo la operacion (header X-Actor-Id; "system" si no viene)
 * @param actorEmail email del usuario (X-Actor-Email; "unknown" si no viene)
 * @param actorRole  rol del usuario (X-Actor-Role; "system" si no viene)
 * @param origin     desde donde se hizo (ip, userAgent, microservicio)
 * @param details    antes y despues de lo relevante: {"before": {...}, "after": {...}}
 *                   (before es null al crear y after es null al eliminar)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AuditEventData(
        @NotNull EntityType entityType,
        @NotBlank String entityId,
        @NotBlank String action,
        @NotBlank String actorId,
        @NotBlank String actorEmail,
        @NotBlank String actorRole,
        @NotNull @Valid Origin origin,
        Map<String, Object> details
) {

    public static final String ACTION_CREATE = "CREATE";
    public static final String ACTION_UPDATE = "UPDATE";
    public static final String ACTION_DELETE = "DELETE";
    public static final String ACTION_STATUS_CHANGE = "STATUS_CHANGE";

    /**
     * @param ip        IP del cliente original (header X-Origin-Ip que envia el BFF)
     * @param userAgent User-Agent de la peticion
     * @param service   microservicio que publico el evento (spring.application.name)
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Origin(
            @NotBlank String ip,
            @NotBlank String userAgent,
            @NotBlank String service
    ) {
    }

}
