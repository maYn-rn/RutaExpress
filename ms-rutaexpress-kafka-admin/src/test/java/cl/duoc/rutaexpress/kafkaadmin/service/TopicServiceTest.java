package cl.duoc.rutaexpress.kafkaadmin.service;

import cl.duoc.rutaexpress.kafkaadmin.dto.CreateTopicRequest;
import cl.duoc.rutaexpress.kafkaadmin.dto.TopicSummaryResponse;
import cl.duoc.rutaexpress.kafkaadmin.exception.InvalidRequestException;
import cl.duoc.rutaexpress.kafkaadmin.exception.ResourceConflictException;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.CreatePartitionsResult;
import org.apache.kafka.clients.admin.CreateTopicsResult;
import org.apache.kafka.clients.admin.DescribeConfigsResult;
import org.apache.kafka.clients.admin.DescribeTopicsResult;
import org.apache.kafka.clients.admin.NewPartitions;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartitionInfo;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.errors.TopicExistsException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static cl.duoc.rutaexpress.kafkaadmin.support.KafkaTestFutures.failed;
import static cl.duoc.rutaexpress.kafkaadmin.support.KafkaTestFutures.ok;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Reglas de negocio de TopicService que los tests del controller reciben ya resueltas. */
@SuppressWarnings("unchecked")
class TopicServiceTest {

    private static final String TOPIC = "shipment-events";
    private static final List<Node> BROKERS = List.of(new Node(1, "b1", 29092), new Node(2, "b2", 29093),
            new Node(3, "b3", 29094));

    private final AdminClient adminClient = mock(AdminClient.class);
    private final TopicService service = new TopicService(adminClient);

    @ParameterizedTest
    @ValueSource(ints = {2, 3})
    void increasePartitionsRechazaUnValorMenorOIgualAlActual(int requested) {
        givenExistingTopic(3);

        assertThatThrownBy(() -> service.increasePartitions(TOPIC, requested))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("debe ser mayor a 3");
        verify(adminClient, never()).createPartitions(anyMap());
    }

    @Test
    void increasePartitionsAumentaCuandoElValorEsMayor() {
        givenExistingTopic(3);
        CreatePartitionsResult result = mock(CreatePartitionsResult.class);
        when(result.all()).thenReturn(ok(null));
        when(adminClient.createPartitions(anyMap())).thenReturn(result);

        TopicSummaryResponse response = service.increasePartitions(TOPIC, 6);

        ArgumentCaptor<Map<String, NewPartitions>> captor = ArgumentCaptor.forClass(Map.class);
        verify(adminClient).createPartitions(captor.capture());
        assertThat(captor.getValue().get(TOPIC).totalCount()).isEqualTo(6);
        assertThat(response.partitions()).isEqualTo(6);
        assertThat(response.replicationFactor()).isEqualTo(3);
    }

    @Test
    void createTopicTraduceTopicExistsAConflicto() {
        CreateTopicsResult result = mock(CreateTopicsResult.class);
        when(result.all()).thenReturn(failed(new TopicExistsException("ya existe")));
        when(adminClient.createTopics(anyCollection())).thenReturn(result);

        assertThatThrownBy(() -> service.createTopic(new CreateTopicRequest(TOPIC, 3, (short) 3, null, null)))
                .isInstanceOf(ResourceConflictException.class)
                .hasMessageContaining(TOPIC);
    }

    private void givenExistingTopic(int partitions) {
        List<TopicPartitionInfo> infos = IntStream.range(0, partitions)
                .mapToObj(p -> new TopicPartitionInfo(p, BROKERS.get(0), BROKERS, BROKERS))
                .toList();
        DescribeTopicsResult topics = mock(DescribeTopicsResult.class);
        when(topics.allTopicNames()).thenReturn(ok(Map.of(TOPIC, new TopicDescription(TOPIC, false, infos))));
        when(adminClient.describeTopics(anyCollection())).thenReturn(topics);

        Config config = new Config(List.of(new ConfigEntry("retention.ms", "2592000000"),
                new ConfigEntry("cleanup.policy", "delete")));
        DescribeConfigsResult configs = mock(DescribeConfigsResult.class);
        when(configs.all()).thenReturn(ok(Map.of(new ConfigResource(ConfigResource.Type.TOPIC, TOPIC), config)));
        when(adminClient.describeConfigs(anyCollection())).thenReturn(configs);
    }

}
