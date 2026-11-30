package cl.duoc.rutaexpress.kafkaadmin.service;

import cl.duoc.rutaexpress.kafkaadmin.dto.ConsumerGroupLagResponse;
import cl.duoc.rutaexpress.kafkaadmin.dto.ConsumerGroupSummaryResponse;
import cl.duoc.rutaexpress.kafkaadmin.dto.PartitionLagResponse;
import cl.duoc.rutaexpress.kafkaadmin.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.ConsumerGroupDescription;
import org.apache.kafka.clients.admin.ConsumerGroupListing;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.ConsumerGroupState;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Consulta consumer groups y calcula su lag:
 * lag de una particion = offset final (endOffset) - offset commiteado por el grupo.
 */
@Service
@RequiredArgsConstructor
public class ConsumerGroupService {

    private static final Duration END_OFFSETS_TIMEOUT = Duration.ofSeconds(10);

    private final AdminClient adminClient;
    private final KafkaConsumer<String, String> offsetsConsumer;

    public List<ConsumerGroupSummaryResponse> listGroups() {
        Collection<ConsumerGroupListing> groups = KafkaFutures.await(adminClient.listConsumerGroups().all());
        return groups.stream()
                .map(group -> new ConsumerGroupSummaryResponse(group.groupId(),
                        group.state().map(ConsumerGroupState::toString).orElse("Unknown")))
                .sorted(Comparator.comparing(ConsumerGroupSummaryResponse::groupId))
                .toList();
    }

    public ConsumerGroupLagResponse getGroupLag(String groupId) {
        ConsumerGroupState state = describeState(groupId);

        Map<TopicPartition, OffsetAndMetadata> committed = KafkaFutures.await(
                adminClient.listConsumerGroupOffsets(groupId).partitionsToOffsetAndMetadata());

        // Particiones sin offset commiteado vienen con valor null: no tienen lag calculable
        Map<TopicPartition, Long> currentOffsets = new HashMap<>();
        committed.forEach((tp, offset) -> {
            if (offset != null) {
                currentOffsets.put(tp, offset.offset());
            }
        });

        Map<TopicPartition, Long> endOffsets = endOffsets(currentOffsets.keySet());

        List<PartitionLagResponse> partitions = currentOffsets.entrySet().stream()
                .map(entry -> {
                    TopicPartition tp = entry.getKey();
                    long current = entry.getValue();
                    long end = endOffsets.getOrDefault(tp, current);
                    return new PartitionLagResponse(tp.topic(), tp.partition(), current, end,
                            Math.max(0, end - current));
                })
                .sorted(Comparator.comparing(PartitionLagResponse::topic)
                        .thenComparingInt(PartitionLagResponse::partition))
                .toList();

        long totalLag = partitions.stream().mapToLong(PartitionLagResponse::lag).sum();
        return new ConsumerGroupLagResponse(groupId, state.toString(), totalLag, partitions);
    }

    private ConsumerGroupState describeState(String groupId) {
        ConsumerGroupDescription description;
        try {
            description = KafkaFutures.await(adminClient.describeConsumerGroups(List.of(groupId)).all()).get(groupId);
        } catch (GroupIdNotFoundException ex) {
            throw groupNotFound(groupId);
        }
        // Kafka responde DEAD para grupos que no existen
        if (description == null || description.state() == ConsumerGroupState.DEAD) {
            throw groupNotFound(groupId);
        }
        return description.state();
    }

    /** KafkaConsumer no es thread-safe: se sincroniza porque el bean es compartido entre requests. */
    private Map<TopicPartition, Long> endOffsets(Collection<TopicPartition> partitions) {
        if (partitions.isEmpty()) {
            return Map.of();
        }
        synchronized (offsetsConsumer) {
            return offsetsConsumer.endOffsets(partitions, END_OFFSETS_TIMEOUT);
        }
    }

    private static ResourceNotFoundException groupNotFound(String groupId) {
        return new ResourceNotFoundException("El consumer group '" + groupId + "' no existe");
    }

}
