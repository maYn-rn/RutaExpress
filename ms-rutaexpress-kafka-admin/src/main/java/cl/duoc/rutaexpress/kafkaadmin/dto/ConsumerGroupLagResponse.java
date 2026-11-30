package cl.duoc.rutaexpress.kafkaadmin.dto;

import java.util.List;

/** Lag de un consumer group por particion, mas el total sumado. */
public record ConsumerGroupLagResponse(
        String groupId,
        String state,
        long totalLag,
        List<PartitionLagResponse> partitions
) {
}
