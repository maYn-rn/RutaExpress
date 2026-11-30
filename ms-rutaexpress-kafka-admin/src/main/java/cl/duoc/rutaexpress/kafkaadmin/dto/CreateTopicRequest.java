package cl.duoc.rutaexpress.kafkaadmin.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Datos para crear un topico. retentionMs y cleanupPolicy son opcionales:
 * sin retentionMs se usa la retencion por defecto del broker y sin
 * cleanupPolicy se usa "delete".
 */
public record CreateTopicRequest(
        @NotBlank(message = "El nombre del topico es obligatorio")
        @Pattern(regexp = NamingRules.TOPIC_NAME, message = "El nombre del topico " + NamingRules.TOPIC_NAME_MESSAGE)
        String name,

        @NotNull(message = "La cantidad de particiones es obligatoria")
        @Min(value = 1, message = "El topico debe tener al menos 1 particion")
        @Max(value = 1000, message = "El topico no puede tener mas de 1000 particiones")
        Integer partitions,

        @NotNull(message = "El factor de replicacion es obligatorio")
        @Min(value = 1, message = "El factor de replicacion debe ser al menos 1")
        @Max(value = Short.MAX_VALUE, message = "El factor de replicacion es demasiado alto")
        Short replicationFactor,

        @Min(value = -1, message = "retentionMs debe ser -1 (sin limite) o un valor positivo en ms")
        Long retentionMs,

        @Pattern(regexp = NamingRules.CLEANUP_POLICY, message = NamingRules.CLEANUP_POLICY_MESSAGE)
        String cleanupPolicy
) {

    public static final String DEFAULT_CLEANUP_POLICY = "delete";

    public String cleanupPolicyOrDefault() {
        return cleanupPolicy == null || cleanupPolicy.isBlank() ? DEFAULT_CLEANUP_POLICY : cleanupPolicy;
    }

}
