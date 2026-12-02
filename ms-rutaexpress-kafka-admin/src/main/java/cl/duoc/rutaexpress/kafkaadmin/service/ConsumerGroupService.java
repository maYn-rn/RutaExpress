package cl.duoc.rutaexpress.kafkaadmin.service;

import cl.duoc.rutaexpress.kafkaadmin.dto.ConsumerGroupLagResponse;
import cl.duoc.rutaexpress.kafkaadmin.dto.ConsumerGroupSummaryResponse;
import cl.duoc.rutaexpress.kafkaadmin.dto.PartitionLagResponse;
import cl.duoc.rutaexpress.kafkaadmin.dto.ResetOffsetsRequest;
import cl.duoc.rutaexpress.kafkaadmin.dto.ResetOffsetsResponse;
import cl.duoc.rutaexpress.kafkaadmin.exception.ResourceConflictException;
import cl.duoc.rutaexpress.kafkaadmin.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.ConsumerGroupDescription;
import org.apache.kafka.clients.admin.ConsumerGroupListing;
import org.apache.kafka.clients.admin.ListOffsetsResult;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.ConsumerGroupState;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.apache.kafka.common.errors.GroupNotEmptyException;
import org.apache.kafka.common.errors.UnknownMemberIdException;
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

    /**
     * Elimina el grupo (y sus offsets commiteados). Solo con el grupo vacio:
     * borrar un grupo con consumidores activos lo dejaria en un estado
     * inconsistente, por eso Kafka tambien lo rechaza (GroupNotEmptyException).
     */
    public void deleteGroup(String groupId) {
        requireEmpty(groupId, "eliminar");
        try {
            KafkaFutures.await(adminClient.deleteConsumerGroups(List.of(groupId)).all());
        } catch (GroupNotEmptyException ex) {
            // Un consumidor se unio entre la verificacion y el borrado
            throw notEmpty(groupId, "eliminar", "tiene consumidores activos");
        } catch (GroupIdNotFoundException ex) {
            throw groupNotFound(groupId);
        }
    }

    /**
     * Reposiciona los offsets del grupo en TODAS las particiones del topico al
     * inicio (earliest) o al final (latest). Solo con el grupo vacio: los
     * consumidores activos sobrescribirian el reset con su proximo commit.
     */
    public ResetOffsetsResponse resetOffsets(String groupId, ResetOffsetsRequest request) {
        requireEmpty(groupId, "reposicionar los offsets de");
        String topic = request.topic().trim();

        // UnknownTopicOrPartitionException -> 404 en el GlobalExceptionHandler
        TopicDescription description = KafkaFutures.await(
                adminClient.describeTopics(List.of(topic)).allTopicNames()).get(topic);

        OffsetSpec spec = request.to() == ResetOffsetsRequest.Target.EARLIEST ? OffsetSpec.earliest() : OffsetSpec.latest();
        Map<TopicPartition, OffsetSpec> query = new HashMap<>();
        description.partitions().forEach(p -> query.put(new TopicPartition(topic, p.partition()), spec));

        Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> offsets =
                KafkaFutures.await(adminClient.listOffsets(query).all());

        Map<TopicPartition, OffsetAndMetadata> newOffsets = new HashMap<>();
        offsets.forEach((tp, info) -> newOffsets.put(tp, new OffsetAndMetadata(info.offset())));
        try {
            KafkaFutures.await(adminClient.alterConsumerGroupOffsets(groupId, newOffsets).all());
        } catch (UnknownMemberIdException ex) {
            // Kafka rechaza el cambio si el grupo dejo de estar vacio entre la verificacion y el reset
            throw notEmpty(groupId, "reposicionar los offsets de", "tiene consumidores activos");
        }

        List<ResetOffsetsResponse.PartitionOffset> partitions = newOffsets.entrySet().stream()
                .map(e -> new ResetOffsetsResponse.PartitionOffset(e.getKey().partition(), e.getValue().offset()))
                .sorted(Comparator.comparingInt(ResetOffsetsResponse.PartitionOffset::partition))
                .toList();
        return new ResetOffsetsResponse(groupId, topic, request.to(), partitions);
    }

    /** 404 si el grupo no existe; 409 si tiene miembros (Stable, rebalanceando, etc). */
    private void requireEmpty(String groupId, String action) {
        ConsumerGroupState state = describeState(groupId);
        if (state != ConsumerGroupState.EMPTY) {
            throw notEmpty(groupId, action, "no esta vacio (estado " + state + ")");
        }
    }

    private static ResourceConflictException notEmpty(String groupId, String action, String reason) {
        return new ResourceConflictException("No se puede " + action + " el consumer group '" + groupId + "': "
                + reason + ". Deten sus consumidores y vuelve a intentarlo.");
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
