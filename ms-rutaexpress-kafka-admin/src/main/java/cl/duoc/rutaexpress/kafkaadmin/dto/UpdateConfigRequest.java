package cl.duoc.rutaexpress.kafkaadmin.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

/** Configs a modificar de un topico. Solo se cambian los campos que vienen. */
public record UpdateConfigRequest(
        @Min(value = -1, message = "retentionMs debe ser -1 (sin limite) o un valor positivo en ms")
        Long retentionMs,

        @Pattern(regexp = NamingRules.CLEANUP_POLICY, message = NamingRules.CLEANUP_POLICY_MESSAGE)
        String cleanupPolicy
) {

    @AssertTrue(message = "Debe indicar al menos retentionMs o cleanupPolicy")
    public boolean isAnyFieldPresent() {
        return retentionMs != null || cleanupPolicy != null;
    }

}
