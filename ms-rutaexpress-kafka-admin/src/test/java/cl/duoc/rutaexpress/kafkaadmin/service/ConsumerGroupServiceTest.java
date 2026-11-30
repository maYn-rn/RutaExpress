package cl.duoc.rutaexpress.kafkaadmin.service;

import cl.duoc.rutaexpress.kafkaadmin.dto.ConsumerGroupLagResponse;
import cl.duoc.rutaexpress.kafkaadmin.dto.PartitionLagResponse;
import cl.duoc.rutaexpress.kafkaadmin.exception.ResourceNotFoundException;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.ConsumerGroupDescription;
import org.apache.kafka.clients.admin.DescribeConsumerGroupsResult;
import org.apache.kafka.clients.admin.ListConsumerGroupOffsetsResult;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.ConsumerGroupState;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static cl.duoc.rutaexpress.kafkaadmin.support.KafkaTestFutures.failed;
import static cl.duoc.rutaexpress.kafkaadmin.support.KafkaTestFutures.ok;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class ConsumerGroupServiceTest {

    private static final String GROUP = "notifications-shipment-analytics";
    private static final String TOPIC = "shipment-events";

    private final AdminClient adminClient = mock(AdminClient.class);
    private final KafkaConsumer<String, String> offsetsConsumer = mock(KafkaConsumer.class);
    private final ConsumerGroupService service = new ConsumerGroupService(adminClient, offsetsConsumer);

    @Test
    void calculaLagPorParticionYTotal() {
        givenGroupState(ConsumerGroupState.STABLE);
        Map<TopicPartition, OffsetAndMetadata> committed = new HashMap<>();
        committed.put(tp(2), new OffsetAndMetadata(7));
        committed.put(tp(0), new OffsetAndMetadata(10));
        committed.put(tp(1), new OffsetAndMetadata(20));
        givenCommitted(committed);
        when(offsetsConsumer.endOffsets(anyCollection(), any(Duration.class)))
                .thenReturn(Map.of(tp(0), 15L, tp(1), 20L, tp(2), 10L));

        ConsumerGroupLagResponse response = service.getGroupLag(GROUP);

        assertThat(response.groupId()).isEqualTo(GROUP);
        assertThat(response.state()).isEqualTo("Stable");
        assertThat(response.partitions()).containsExactly(        // ordenadas por topico y particion
                new PartitionLagResponse(TOPIC, 0, 10, 15, 5),
                new PartitionLagResponse(TOPIC, 1, 20, 20, 0),
                new PartitionLagResponse(TOPIC, 2, 7, 10, 3));
        assertThat(response.totalLag()).isEqualTo(8);
    }

    @Test
    void ignoraParticionesSinOffsetCommiteadoYNuncaDaLagNegativo() {
        givenGroupState(ConsumerGroupState.EMPTY);
        Map<TopicPartition, OffsetAndMetadata> committed = new HashMap<>();
        committed.put(tp(0), new OffsetAndMetadata(12));
        committed.put(tp(1), null);                     // sin commit: no hay lag calculable
        givenCommitted(committed);
        // endOffset menor al commiteado (ej. topico recreado): el lag no puede ser negativo
        when(offsetsConsumer.endOffsets(anyCollection(), any(Duration.class))).thenReturn(Map.of(tp(0), 4L));

        ConsumerGroupLagResponse response = service.getGroupLag(GROUP);

        assertThat(response.partitions()).containsExactly(new PartitionLagResponse(TOPIC, 0, 12, 4, 0));
        assertThat(response.totalLag()).isZero();
    }

    @Test
    void grupoSinOffsetsDevuelveLagCeroSinConsultarEndOffsets() {
        givenGroupState(ConsumerGroupState.EMPTY);
        givenCommitted(Map.of());

        ConsumerGroupLagResponse response = service.getGroupLag(GROUP);

        assertThat(response.partitions()).isEmpty();
        assertThat(response.totalLag()).isZero();
        verify(offsetsConsumer, never()).endOffsets(anyCollection(), any(Duration.class));
    }

    @Test
    void grupoEnEstadoDeadSeInformaComoNoEncontrado() {
        givenGroupState(ConsumerGroupState.DEAD);

        assertThatThrownBy(() -> service.getGroupLag(GROUP))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(GROUP);
    }

    @Test
    void groupIdNotFoundSeInformaComoNoEncontrado() {
        DescribeConsumerGroupsResult result = mock(DescribeConsumerGroupsResult.class);
        when(result.all()).thenReturn(failed(new GroupIdNotFoundException("no existe")));
        when(adminClient.describeConsumerGroups(anyCollection())).thenReturn(result);

        assertThatThrownBy(() -> service.getGroupLag(GROUP)).isInstanceOf(ResourceNotFoundException.class);
    }

    private void givenGroupState(ConsumerGroupState state) {
        ConsumerGroupDescription description = mock(ConsumerGroupDescription.class);
        when(description.state()).thenReturn(state);
        DescribeConsumerGroupsResult result = mock(DescribeConsumerGroupsResult.class);
        when(result.all()).thenReturn(ok(Map.of(GROUP, description)));
        when(adminClient.describeConsumerGroups(List.of(GROUP))).thenReturn(result);
    }

    private void givenCommitted(Map<TopicPartition, OffsetAndMetadata> committed) {
        ListConsumerGroupOffsetsResult result = mock(ListConsumerGroupOffsetsResult.class);
        when(result.partitionsToOffsetAndMetadata()).thenReturn(ok(committed));
        when(adminClient.listConsumerGroupOffsets(GROUP)).thenReturn(result);
    }

    private static TopicPartition tp(int partition) {
        return new TopicPartition(TOPIC, partition);
    }

}
