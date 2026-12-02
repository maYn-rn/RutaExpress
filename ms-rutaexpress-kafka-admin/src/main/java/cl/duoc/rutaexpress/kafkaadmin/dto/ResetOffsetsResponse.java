package cl.duoc.rutaexpress.kafkaadmin.dto;

import java.util.List;

/** Resultado del reset: offset nuevo del grupo en cada particion del topico. */
public record ResetOffsetsResponse(
        String groupId,
        String topic,
        ResetOffsetsRequest.Target to,
        List<PartitionOffset> partitions
) {

    public record PartitionOffset(int partition, long offset) {
    }

}
