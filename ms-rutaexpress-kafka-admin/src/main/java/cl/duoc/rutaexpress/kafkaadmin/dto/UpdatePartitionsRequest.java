package cl.duoc.rutaexpress.kafkaadmin.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Nueva cantidad total de particiones de un topico (solo puede aumentar). */
public record UpdatePartitionsRequest(
        @NotNull(message = "newPartitionCount es obligatorio")
        @Min(value = 1, message = "newPartitionCount debe ser al menos 1")
        @Max(value = 1000, message = "newPartitionCount no puede superar 1000")
        Integer newPartitionCount
) {
}
