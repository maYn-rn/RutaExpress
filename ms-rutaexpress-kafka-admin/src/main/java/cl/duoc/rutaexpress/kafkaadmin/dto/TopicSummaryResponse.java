package cl.duoc.rutaexpress.kafkaadmin.dto;

/** Resumen de un topico: particiones, replicacion y configs principales. */
public record TopicSummaryResponse(
        String name,
        int partitions,
        int replicationFactor,
        Long retentionMs,
        String cleanupPolicy
) {
}
