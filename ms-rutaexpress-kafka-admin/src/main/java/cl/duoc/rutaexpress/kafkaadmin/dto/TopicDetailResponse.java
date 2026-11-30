package cl.duoc.rutaexpress.kafkaadmin.dto;

import java.util.List;
import java.util.Map;

/** Detalle completo de un topico: estado de cada particion y todas sus configs. */
public record TopicDetailResponse(
        String name,
        int partitionCount,
        int replicationFactor,
        List<PartitionInfoResponse> partitions,
        Map<String, String> configs
) {
}
