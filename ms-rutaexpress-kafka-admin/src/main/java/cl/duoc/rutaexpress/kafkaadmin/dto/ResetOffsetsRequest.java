package cl.duoc.rutaexpress.kafkaadmin.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.Locale;

/**
 * Body de POST /consumer-groups/{groupId}/reset-offsets.
 *
 * @param topic topico cuyas particiones se reposicionan (todas)
 * @param to    earliest = reprocesar desde el inicio; latest = saltar lo pendiente
 */
public record ResetOffsetsRequest(
        @NotBlank(message = "El topico es obligatorio") String topic,
        @NotNull(message = "El destino 'to' es obligatorio (earliest o latest)") Target to
) {

    public enum Target {
        EARLIEST, LATEST;

        /** Acepta "earliest" / "LATEST" etc; cualquier otro valor -> 400 (JSON invalido). */
        @JsonCreator
        public static Target from(String value) {
            return value == null ? null : Target.valueOf(value.trim().toUpperCase(Locale.ROOT));
        }

        @JsonValue
        public String json() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

}
