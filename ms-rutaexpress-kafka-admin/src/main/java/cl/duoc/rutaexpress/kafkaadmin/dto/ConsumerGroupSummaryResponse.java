package cl.duoc.rutaexpress.kafkaadmin.dto;

/** Consumer group y su estado (Stable, Empty, PreparingRebalance, etc). */
public record ConsumerGroupSummaryResponse(String groupId, String state) {
}
