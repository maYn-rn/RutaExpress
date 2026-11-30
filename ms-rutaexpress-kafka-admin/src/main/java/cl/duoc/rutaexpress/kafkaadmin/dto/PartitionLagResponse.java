package cl.duoc.rutaexpress.kafkaadmin.dto;

/** Lag de una particion: mensajes que el grupo aun no ha consumido. */
public record PartitionLagResponse(
        String topic,
        int partition,
        long currentOffset,
        long endOffset,
        long lag
) {
}
