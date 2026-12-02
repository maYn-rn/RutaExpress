package cl.duoc.rutaexpress.kafkaadmin.service;

import cl.duoc.rutaexpress.kafkaadmin.dto.ResetOffsetsRequest;
import cl.duoc.rutaexpress.kafkaadmin.dto.ResetOffsetsResponse;
import cl.duoc.rutaexpress.kafkaadmin.exception.ResourceConflictException;
import cl.duoc.rutaexpress.kafkaadmin.exception.ResourceNotFoundException;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AlterConsumerGroupOffsetsResult;
import org.apache.kafka.clients.admin.ConsumerGroupDescription;
import org.apache.kafka.clients.admin.DeleteConsumerGroupsResult;
import org.apache.kafka.clients.admin.DescribeConsumerGroupsResult;
import org.apache.kafka.clients.admin.DescribeTopicsResult;
import org.apache.kafka.clients.admin.ListOffsetsResult;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.ConsumerGroupState;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.TopicPartitionInfo;
import org.apache.kafka.common.errors.GroupNotEmptyException;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static cl.duoc.rutaexpress.kafkaadmin.support.KafkaTestFutures.failed;
import static cl.duoc.rutaexpress.kafkaadmin.support.KafkaTestFutures.ok;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** DELETE /consumer-groups/{id} y POST /consumer-groups/{id}/reset-offsets: solo con el grupo vacio. */
@SuppressWarnings("unchecked")
class ConsumerGroupAdminOperationsTest {

    private static final String GROUP = "shipments-report";
    private static final String TOPIC = "shipments.events";
    private static final Node NODE = new Node(1, "b1", 29092);

    private final AdminClient adminClient = mock(AdminClient.class);
    private final ConsumerGroupService service =
            new ConsumerGroupService(adminClient, mock(KafkaConsumer.class));

    // ------------------------------------------------------------ DELETE

    @Test
    void eliminaUnGrupoVacio() {
        givenGroupState(ConsumerGroupState.EMPTY);
        DeleteConsumerGroupsResult result = mock(DeleteConsumerGroupsResult.class);
        when(result.all()).thenReturn(ok(null));
        when(adminClient.deleteConsumerGroups(List.of(GROUP))).thenReturn(result);

        service.deleteGroup(GROUP);

        verify(adminClient).deleteConsumerGroups(List.of(GROUP));
    }

    @Test
    void noEliminaUnGrupoConConsumidoresActivos() {
        givenGroupState(ConsumerGroupState.STABLE);

        assertThatThrownBy(() -> service.deleteGroup(GROUP))
                .isInstanceOf(ResourceConflictException.class)
                .hasMessageContaining(GROUP)
                .hasMessageContaining("Stable");
        verify(adminClient, never()).deleteConsumerGroups(anyCollection());
    }

    @Test
    void siUnConsumidorSeUneAntesDelBorradoResponde409() {
        givenGroupState(ConsumerGroupState.EMPTY);
        DeleteConsumerGroupsResult result = mock(DeleteConsumerGroupsResult.class);
        when(result.all()).thenReturn(failed(new GroupNotEmptyException("carrera")));
        when(adminClient.deleteConsumerGroups(List.of(GROUP))).thenReturn(result);

        assertThatThrownBy(() -> service.deleteGroup(GROUP)).isInstanceOf(ResourceConflictException.class);
    }

    @Test
    void eliminarUnGrupoInexistenteResponde404() {
        givenGroupState(ConsumerGroupState.DEAD);

        assertThatThrownBy(() -> service.deleteGroup(GROUP)).isInstanceOf(ResourceNotFoundException.class);
        verify(adminClient, never()).deleteConsumerGroups(anyCollection());
    }

    // ------------------------------------------------------- RESET OFFSETS

    @Test
    void resetAEarliestPosicionaTodasLasParticionesAlInicio() {
        givenGroupState(ConsumerGroupState.EMPTY);
        givenTopicWithPartitions(3);
        givenListOffsets(Map.of(tp(0), 0L, tp(1), 0L, tp(2), 0L));
        givenAlterOk();

        ResetOffsetsResponse response = service.resetOffsets(GROUP,
                new ResetOffsetsRequest(TOPIC, ResetOffsetsRequest.Target.EARLIEST));

        ArgumentCaptor<Map<TopicPartition, OffsetSpec>> query = ArgumentCaptor.forClass(Map.class);
        verify(adminClient).listOffsets(query.capture());
        assertThat(query.getValue()).containsOnlyKeys(tp(0), tp(1), tp(2));
        assertThat(query.getValue().values()).allMatch(spec -> spec instanceof OffsetSpec.EarliestSpec);

        ArgumentCaptor<Map<TopicPartition, OffsetAndMetadata>> altered = ArgumentCaptor.forClass(Map.class);
        verify(adminClient).alterConsumerGroupOffsets(eq(GROUP), altered.capture());
        assertThat(altered.getValue()).containsOnlyKeys(tp(0), tp(1), tp(2));

        assertThat(response.groupId()).isEqualTo(GROUP);
        assertThat(response.topic()).isEqualTo(TOPIC);
        assertThat(response.to()).isEqualTo(ResetOffsetsRequest.Target.EARLIEST);
        assertThat(response.partitions()).containsExactly(
                new ResetOffsetsResponse.PartitionOffset(0, 0),
                new ResetOffsetsResponse.PartitionOffset(1, 0),
                new ResetOffsetsResponse.PartitionOffset(2, 0));
    }

    @Test
    void resetALatestUsaElOffsetFinalDeCadaParticion() {
        givenGroupState(ConsumerGroupState.EMPTY);
        givenTopicWithPartitions(2);
        givenListOffsets(Map.of(tp(0), 15L, tp(1), 9L));
        givenAlterOk();

        ResetOffsetsResponse response = service.resetOffsets(GROUP,
                new ResetOffsetsRequest(TOPIC, ResetOffsetsRequest.Target.LATEST));

        ArgumentCaptor<Map<TopicPartition, OffsetSpec>> query = ArgumentCaptor.forClass(Map.class);
        verify(adminClient).listOffsets(query.capture());
        assertThat(query.getValue().values()).allMatch(spec -> spec instanceof OffsetSpec.LatestSpec);
        assertThat(response.partitions()).containsExactly(
                new ResetOffsetsResponse.PartitionOffset(0, 15),
                new ResetOffsetsResponse.PartitionOffset(1, 9));
    }

    @Test
    void noReseteaUnGrupoConConsumidoresActivos() {
        givenGroupState(ConsumerGroupState.STABLE);

        assertThatThrownBy(() -> service.resetOffsets(GROUP,
                new ResetOffsetsRequest(TOPIC, ResetOffsetsRequest.Target.EARLIEST)))
                .isInstanceOf(ResourceConflictException.class);
        verify(adminClient, never()).alterConsumerGroupOffsets(anyString(), anyMap());
    }

    @Test
    void resetSobreTopicoInexistentePropagaUnknownTopic() {
        givenGroupState(ConsumerGroupState.EMPTY);
        DescribeTopicsResult result = mock(DescribeTopicsResult.class);
        when(result.allTopicNames()).thenReturn(failed(new UnknownTopicOrPartitionException("no existe")));
        when(adminClient.describeTopics(List.of("no-existe"))).thenReturn(result);

        // El GlobalExceptionHandler lo traduce a 404
        assertThatThrownBy(() -> service.resetOffsets(GROUP,
                new ResetOffsetsRequest("no-existe", ResetOffsetsRequest.Target.LATEST)))
                .isInstanceOf(UnknownTopicOrPartitionException.class);
        verify(adminClient, never()).alterConsumerGroupOffsets(anyString(), anyMap());
    }

    // ---------------------------------------------------------------- helpers

    private void givenGroupState(ConsumerGroupState state) {
        ConsumerGroupDescription description = mock(ConsumerGroupDescription.class);
        when(description.state()).thenReturn(state);
        DescribeConsumerGroupsResult result = mock(DescribeConsumerGroupsResult.class);
        when(result.all()).thenReturn(ok(Map.of(GROUP, description)));
        when(adminClient.describeConsumerGroups(List.of(GROUP))).thenReturn(result);
    }

    private void givenTopicWithPartitions(int count) {
        List<TopicPartitionInfo> partitions = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            partitions.add(new TopicPartitionInfo(i, NODE, List.of(NODE), List.of(NODE)));
        }
        DescribeTopicsResult result = mock(DescribeTopicsResult.class);
        when(result.allTopicNames()).thenReturn(ok(Map.of(TOPIC, new TopicDescription(TOPIC, false, partitions))));
        when(adminClient.describeTopics(List.of(TOPIC))).thenReturn(result);
    }

    private void givenListOffsets(Map<TopicPartition, Long> offsets) {
        Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> infos = new java.util.HashMap<>();
        offsets.forEach((tp, offset) ->
                infos.put(tp, new ListOffsetsResult.ListOffsetsResultInfo(offset, -1L, Optional.empty())));
        ListOffsetsResult result = mock(ListOffsetsResult.class);
        when(result.all()).thenReturn(ok(infos));
        when(adminClient.listOffsets(anyMap())).thenReturn(result);
    }

    private void givenAlterOk() {
        AlterConsumerGroupOffsetsResult result = mock(AlterConsumerGroupOffsetsResult.class);
        when(result.all()).thenReturn(ok(null));
        when(adminClient.alterConsumerGroupOffsets(eq(GROUP), anyMap())).thenReturn(result);
    }

    private static TopicPartition tp(int partition) {
        return new TopicPartition(TOPIC, partition);
    }

}
