package cl.duoc.rutaexpress.kafkaadmin.service;

import cl.duoc.rutaexpress.kafkaadmin.dto.CreateTopicRequest;
import cl.duoc.rutaexpress.kafkaadmin.dto.PartitionInfoResponse;
import cl.duoc.rutaexpress.kafkaadmin.dto.TopicDetailResponse;
import cl.duoc.rutaexpress.kafkaadmin.dto.TopicSummaryResponse;
import cl.duoc.rutaexpress.kafkaadmin.dto.UpdateConfigRequest;
import cl.duoc.rutaexpress.kafkaadmin.exception.InvalidRequestException;
import cl.duoc.rutaexpress.kafkaadmin.exception.ResourceConflictException;
import cl.duoc.rutaexpress.kafkaadmin.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.CreateTopicsResult;
import org.apache.kafka.clients.admin.NewPartitions;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartitionInfo;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.config.TopicConfig;
import org.apache.kafka.common.errors.TopicExistsException;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * Operaciones sobre topicos usando el AdminClient de Kafka.
 * Los topicos internos (__consumer_offsets, etc.) no se listan.
 */
@Service
@RequiredArgsConstructor
public class TopicService {

    private final AdminClient adminClient;

    public List<TopicSummaryResponse> listTopics() {
        Set<String> names = KafkaFutures.await(adminClient.listTopics().names());
        if (names.isEmpty()) {
            return List.of();
        }
        Map<String, TopicDescription> descriptions =
                KafkaFutures.await(adminClient.describeTopics(names).allTopicNames());
        Map<String, Config> configs = describeConfigs(names);

        return descriptions.values().stream()
                .map(description -> toSummary(description, configs.get(description.name())))
                .sorted(Comparator.comparing(TopicSummaryResponse::name))
                .toList();
    }

    public TopicDetailResponse getTopic(String name) {
        TopicDescription description = describeTopic(name);
        Config config = describeConfigs(List.of(name)).get(name);

        List<PartitionInfoResponse> partitions = description.partitions().stream()
                .sorted(Comparator.comparingInt(TopicPartitionInfo::partition))
                .map(p -> new PartitionInfoResponse(
                        p.partition(),
                        p.leader() == null || p.leader().isEmpty() ? null : p.leader().id(),
                        nodeIds(p.replicas()),
                        nodeIds(p.isr())))
                .toList();

        Map<String, String> allConfigs = new TreeMap<>();
        if (config != null) {
            config.entries().forEach(entry -> allConfigs.put(entry.name(), entry.value()));
        }

        return new TopicDetailResponse(description.name(), partitions.size(),
                replicationFactor(description), partitions, allConfigs);
    }

    public TopicSummaryResponse createTopic(CreateTopicRequest request) {
        Map<String, String> topicConfigs = new HashMap<>();
        topicConfigs.put(TopicConfig.CLEANUP_POLICY_CONFIG, request.cleanupPolicyOrDefault());
        if (request.retentionMs() != null) {
            topicConfigs.put(TopicConfig.RETENTION_MS_CONFIG, request.retentionMs().toString());
        }

        NewTopic newTopic = new NewTopic(request.name(),
                Optional.of(request.partitions()), Optional.of(request.replicationFactor()))
                .configs(topicConfigs);

        CreateTopicsResult result = adminClient.createTopics(List.of(newTopic));
        try {
            KafkaFutures.await(result.all());
        } catch (TopicExistsException ex) {
            throw new ResourceConflictException("El topico '" + request.name() + "' ya existe");
        }

        // La respuesta de createTopics ya trae particiones, replicacion y configs efectivas
        Config created = KafkaFutures.await(result.config(request.name()));
        return new TopicSummaryResponse(
                request.name(),
                KafkaFutures.await(result.numPartitions(request.name())),
                KafkaFutures.await(result.replicationFactor(request.name())),
                parseLong(configValue(created, TopicConfig.RETENTION_MS_CONFIG)),
                configValue(created, TopicConfig.CLEANUP_POLICY_CONFIG));
    }

    public TopicSummaryResponse increasePartitions(String name, int newPartitionCount) {
        TopicSummaryResponse current = getSummary(name);
        if (newPartitionCount <= current.partitions()) {
            throw new InvalidRequestException("Kafka no permite reducir ni mantener la cantidad de particiones: el topico '"
                    + name + "' tiene " + current.partitions() + " particiones y se pidieron " + newPartitionCount
                    + ". El nuevo valor debe ser mayor a " + current.partitions());
        }

        try {
            KafkaFutures.await(adminClient.createPartitions(
                    Map.of(name, NewPartitions.increaseTo(newPartitionCount))).all());
        } catch (UnknownTopicOrPartitionException ex) {
            throw topicNotFound(name);
        }

        return new TopicSummaryResponse(name, newPartitionCount, current.replicationFactor(),
                current.retentionMs(), current.cleanupPolicy());
    }

    public TopicSummaryResponse updateConfig(String name, UpdateConfigRequest request) {
        TopicSummaryResponse current = getSummary(name);

        List<AlterConfigOp> ops = new ArrayList<>();
        if (request.retentionMs() != null) {
            ops.add(new AlterConfigOp(new ConfigEntry(TopicConfig.RETENTION_MS_CONFIG,
                    request.retentionMs().toString()), AlterConfigOp.OpType.SET));
        }
        if (request.cleanupPolicy() != null) {
            ops.add(new AlterConfigOp(new ConfigEntry(TopicConfig.CLEANUP_POLICY_CONFIG,
                    request.cleanupPolicy()), AlterConfigOp.OpType.SET));
        }

        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, name);
        try {
            KafkaFutures.await(adminClient.incrementalAlterConfigs(Map.of(resource, ops)).all());
        } catch (UnknownTopicOrPartitionException ex) {
            throw topicNotFound(name);
        }

        return new TopicSummaryResponse(name, current.partitions(), current.replicationFactor(),
                request.retentionMs() != null ? request.retentionMs() : current.retentionMs(),
                request.cleanupPolicy() != null ? request.cleanupPolicy() : current.cleanupPolicy());
    }

    public void deleteTopic(String name) {
        try {
            KafkaFutures.await(adminClient.deleteTopics(List.of(name)).all());
        } catch (UnknownTopicOrPartitionException ex) {
            throw topicNotFound(name);
        }
    }

    private TopicSummaryResponse getSummary(String name) {
        TopicDescription description = describeTopic(name);
        return toSummary(description, describeConfigs(List.of(name)).get(name));
    }

    private TopicDescription describeTopic(String name) {
        try {
            return KafkaFutures.await(adminClient.describeTopics(List.of(name)).allTopicNames()).get(name);
        } catch (UnknownTopicOrPartitionException ex) {
            throw topicNotFound(name);
        }
    }

    private Map<String, Config> describeConfigs(Collection<String> topicNames) {
        List<ConfigResource> resources = topicNames.stream()
                .map(topic -> new ConfigResource(ConfigResource.Type.TOPIC, topic))
                .toList();
        Map<ConfigResource, Config> byResource;
        try {
            byResource = KafkaFutures.await(adminClient.describeConfigs(resources).all());
        } catch (UnknownTopicOrPartitionException ex) {
            throw new ResourceNotFoundException("El topico no existe");
        }
        Map<String, Config> byTopic = new HashMap<>();
        byResource.forEach((resource, config) -> byTopic.put(resource.name(), config));
        return byTopic;
    }

    private static TopicSummaryResponse toSummary(TopicDescription description, Config config) {
        return new TopicSummaryResponse(
                description.name(),
                description.partitions().size(),
                replicationFactor(description),
                parseLong(configValue(config, TopicConfig.RETENTION_MS_CONFIG)),
                configValue(config, TopicConfig.CLEANUP_POLICY_CONFIG));
    }

    private static int replicationFactor(TopicDescription description) {
        return description.partitions().isEmpty() ? 0 : description.partitions().get(0).replicas().size();
    }

    private static List<Integer> nodeIds(List<Node> nodes) {
        return nodes.stream().map(Node::id).toList();
    }

    private static String configValue(Config config, String key) {
        if (config == null) {
            return null;
        }
        ConfigEntry entry = config.get(key);
        return entry == null ? null : entry.value();
    }

    private static Long parseLong(String value) {
        return value == null ? null : Long.valueOf(value);
    }

    private static ResourceNotFoundException topicNotFound(String name) {
        return new ResourceNotFoundException("El topico '" + name + "' no existe");
    }

}
