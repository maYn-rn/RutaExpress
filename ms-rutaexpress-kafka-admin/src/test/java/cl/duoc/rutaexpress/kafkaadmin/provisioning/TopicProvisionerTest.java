package cl.duoc.rutaexpress.kafkaadmin.provisioning;

import cl.duoc.rutaexpress.kafkaadmin.provisioning.TopicProvisioningProperties.TopicSpec;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.AlterConfigsResult;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.CreateTopicsResult;
import org.apache.kafka.clients.admin.DescribeClusterResult;
import org.apache.kafka.clients.admin.DescribeConfigsResult;
import org.apache.kafka.clients.admin.ListTopicsResult;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.errors.TopicExistsException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.DefaultApplicationArguments;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static cl.duoc.rutaexpress.kafkaadmin.support.KafkaTestFutures.failed;
import static cl.duoc.rutaexpress.kafkaadmin.support.KafkaTestFutures.ok;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class TopicProvisionerTest {

    private static final long FIVE_DAYS = 432_000_000L;
    private static final long TEN_DAYS = 864_000_000L;
    private static final long TWENTY_ONE_DAYS = 1_814_400_000L;
    private static final long ONE_DAY = 86_400_000L;
    private static final List<Node> THREE_BROKERS = List.of(new Node(1, "b1", 29092), new Node(2, "b2", 29093),
            new Node(3, "b3", 29094));

    // Los mismos topicos que declara application.yml (Caso 3 / EP5)
    private static final TopicSpec SHIPMENTS =
            new TopicSpec("shipments.events", 3, (short) 3, FIVE_DAYS, "delete", 2, null, null);
    private static final TopicSpec AUDIT =
            new TopicSpec("audit.timeline", 3, (short) 3, TWENTY_ONE_DAYS, "compact,delete", 2, ONE_DAY, "0.5");
    private static final TopicSpec SHIPMENTS_AUDIT_DLT =
            new TopicSpec("shipments.events.audit.DLT", 3, (short) 3, TEN_DAYS, "delete", 2, null, null);

    private final AdminClient adminClient = mock(AdminClient.class);
    /** Configs actuales de los topicos que "ya existen" en el cluster simulado. */
    private final Map<String, Config> existingConfigs = new HashMap<>();

    @Test
    void creaFaltantesOmiteIgualesYActualizaLosQueDifieren() {
        givenBrokers(THREE_BROKERS);
        // audit.timeline ya existe con la misma config -> OMITIDO
        existingConfigs.put("audit.timeline", auditConfig(TWENTY_ONE_DAYS));
        // la DLT ya existe con retencion de 7 dias -> ACTUALIZADO
        existingConfigs.put("shipments.events.audit.DLT", config("cleanup.policy", "delete",
                "retention.ms", "604800000", "min.insync.replicas", "2"));
        givenExistingTopics();
        givenCreateOk();
        givenAlterOk();

        provisioner(SHIPMENTS, AUDIT, SHIPMENTS_AUDIT_DLT).run(new DefaultApplicationArguments());

        // Solo se crea el faltante, con particiones, RF y configs declaradas
        ArgumentCaptor<Collection<NewTopic>> created = ArgumentCaptor.forClass(Collection.class);
        verify(adminClient, times(1)).createTopics(created.capture());
        NewTopic newTopic = created.getValue().iterator().next();
        assertThat(newTopic.name()).isEqualTo("shipments.events");
        assertThat(newTopic.numPartitions()).isEqualTo(3);
        assertThat(newTopic.replicationFactor()).isEqualTo((short) 3);
        assertThat(newTopic.configs()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "retention.ms", String.valueOf(FIVE_DAYS),
                "cleanup.policy", "delete",
                "min.insync.replicas", "2"));

        // Solo se altera el que difiere, y solo la config distinta (no se tocan particiones)
        ArgumentCaptor<Map<ConfigResource, Collection<AlterConfigOp>>> altered = ArgumentCaptor.forClass(Map.class);
        verify(adminClient, times(1)).incrementalAlterConfigs(altered.capture());
        Map<ConfigResource, Collection<AlterConfigOp>> ops = altered.getValue();
        assertThat(ops).containsOnlyKeys(new ConfigResource(ConfigResource.Type.TOPIC, "shipments.events.audit.DLT"));
        AlterConfigOp op = ops.values().iterator().next().iterator().next();
        assertThat(ops.values().iterator().next()).hasSize(1);
        assertThat(op.opType()).isEqualTo(AlterConfigOp.OpType.SET);
        assertThat(op.configEntry().name()).isEqualTo("retention.ms");
        assertThat(op.configEntry().value()).isEqualTo(String.valueOf(TEN_DAYS));
        verify(adminClient, never()).createPartitions(anyMap());
    }

    @Test
    void creaAuditTimelineConCompactDeleteYSusConfigsDeCompactacion() {
        givenBrokers(THREE_BROKERS);
        givenExistingTopics();
        givenCreateOk();

        provisioner(AUDIT).run(new DefaultApplicationArguments());

        ArgumentCaptor<Collection<NewTopic>> created = ArgumentCaptor.forClass(Collection.class);
        verify(adminClient).createTopics(created.capture());
        assertThat(created.getValue().iterator().next().configs()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "cleanup.policy", "compact,delete",
                "retention.ms", String.valueOf(TWENTY_ONE_DAYS),
                "min.insync.replicas", "2",
                "delete.retention.ms", String.valueOf(ONE_DAY),
                "min.cleanable.dirty.ratio", "0.5"));
    }

    @Test
    void actualizaTodasLasConfigsQueDifierenEnUnaSolaOperacion() {
        givenBrokers(THREE_BROKERS);
        // existe con la politica y retencion antiguas
        existingConfigs.put("audit.timeline", config("cleanup.policy", "delete", "retention.ms", "604800000",
                "min.insync.replicas", "2", "delete.retention.ms", String.valueOf(ONE_DAY),
                "min.cleanable.dirty.ratio", "0.5"));
        givenExistingTopics();
        givenAlterOk();

        provisioner(AUDIT).run(new DefaultApplicationArguments());

        ArgumentCaptor<Map<ConfigResource, Collection<AlterConfigOp>>> altered = ArgumentCaptor.forClass(Map.class);
        verify(adminClient).incrementalAlterConfigs(altered.capture());
        Map<String, String> changed = new HashMap<>();
        altered.getValue().values().iterator().next()
                .forEach(op -> changed.put(op.configEntry().name(), op.configEntry().value()));
        assertThat(changed).containsExactlyInAnyOrderEntriesOf(Map.of(
                "cleanup.policy", "compact,delete",
                "retention.ms", String.valueOf(TWENTY_ONE_DAYS)));
    }

    @Test
    void noBorraTopicosViejosQueYaNoEstanDeclarados() {
        givenBrokers(THREE_BROKERS);
        existingConfigs.put("legacy-topic-a", config("cleanup.policy", "delete"));
        existingConfigs.put("legacy-topic-b", config("cleanup.policy", "compact"));
        existingConfigs.put("shipments.events", shipmentsConfig());
        givenExistingTopics();

        provisioner(SHIPMENTS).run(new DefaultApplicationArguments());

        verify(adminClient, never()).deleteTopics(anyCollection());
        verify(adminClient, never()).createTopics(anyCollection());
        verify(adminClient, never()).incrementalAlterConfigs(anyMap());
    }

    @Test
    void esIdempotenteSiTodoExisteYCoincideNoCreaNiAltera() {
        givenBrokers(THREE_BROKERS);
        existingConfigs.put("shipments.events", shipmentsConfig());
        existingConfigs.put("audit.timeline", auditConfig(TWENTY_ONE_DAYS));
        givenExistingTopics();

        provisioner(SHIPMENTS, AUDIT).run(new DefaultApplicationArguments());

        verify(adminClient, never()).createTopics(anyCollection());
        verify(adminClient, never()).incrementalAlterConfigs(anyMap());
    }

    @Test
    void siOtroProcesoLoCreaAntesSeReconciliaComoExistente() {
        givenBrokers(THREE_BROKERS);
        existingConfigs.put("audit.timeline", config("cleanup.policy", "delete"));  // existe en el cluster...
        givenExistingTopics();
        ListTopicsResult staleList = mock(ListTopicsResult.class);                  // ...pero listTopics aun no lo ve
        when(staleList.names()).thenReturn(ok(Set.of()));
        when(adminClient.listTopics()).thenReturn(staleList);
        CreateTopicsResult result = mock(CreateTopicsResult.class);
        when(result.all()).thenReturn(failed(new TopicExistsException("carrera")));
        when(adminClient.createTopics(anyCollection())).thenReturn(result);
        givenAlterOk();

        assertThatCode(() -> provisioner(AUDIT).run(new DefaultApplicationArguments()))
                .doesNotThrowAnyException();

        verify(adminClient).incrementalAlterConfigs(anyMap());
    }

    @Test
    void noLanzaExcepcionSiElClusterNoResponde() {
        DescribeClusterResult cluster = mock(DescribeClusterResult.class);
        when(cluster.nodes()).thenReturn(failed(new TimeoutException("sin brokers")));
        when(adminClient.describeCluster()).thenReturn(cluster);

        TopicProvisioner provisioner = provisioner(SHIPMENTS);
        assertThatCode(() -> provisioner.run(new DefaultApplicationArguments())).doesNotThrowAnyException();

        verify(adminClient, times(3)).describeCluster();      // reintenta maxAttempts veces
        verify(adminClient, never()).listTopics();
        verify(adminClient, never()).createTopics(anyCollection());
    }

    @Test
    void esperaHastaTenerTantosBrokersComoElReplicationFactor() {
        DescribeClusterResult oneBroker = mock(DescribeClusterResult.class);
        when(oneBroker.nodes()).thenReturn(ok(List.of(THREE_BROKERS.get(0))));
        DescribeClusterResult allBrokers = mock(DescribeClusterResult.class);
        when(allBrokers.nodes()).thenReturn(ok(THREE_BROKERS));
        when(adminClient.describeCluster()).thenReturn(oneBroker, allBrokers);
        givenExistingTopics();
        givenCreateOk();

        provisioner(SHIPMENTS).run(new DefaultApplicationArguments());

        verify(adminClient, times(2)).describeCluster();
        verify(adminClient).createTopics(anyCollection());
    }

    @Test
    void noLanzaExcepcionSiElAdminClientFallaInesperadamente() {
        givenBrokers(THREE_BROKERS);
        when(adminClient.listTopics()).thenThrow(new IllegalStateException("cliente cerrado"));

        assertThatCode(() -> provisioner(SHIPMENTS).run(new DefaultApplicationArguments()))
                .doesNotThrowAnyException();
    }

    @Test
    void unErrorEnUnTopicoNoFrenaLosDemas() {
        givenBrokers(THREE_BROKERS);
        givenExistingTopics();
        CreateTopicsResult failing = mock(CreateTopicsResult.class);
        when(failing.all()).thenReturn(failed(new TimeoutException("timeout")));
        CreateTopicsResult okResult = mock(CreateTopicsResult.class);
        when(okResult.all()).thenReturn(ok(null));
        when(adminClient.createTopics(anyCollection())).thenReturn(failing, okResult);

        assertThatCode(() -> provisioner(SHIPMENTS, AUDIT).run(new DefaultApplicationArguments()))
                .doesNotThrowAnyException();

        verify(adminClient, times(2)).createTopics(anyCollection());
    }

    @Test
    void deshabilitadoNoContactaAlCluster() {
        new TopicProvisioner(adminClient, new TopicProvisioningProperties(false, 3, 1, List.of(SHIPMENTS)))
                .run(new DefaultApplicationArguments());

        verify(adminClient, never()).describeCluster();
    }

    // ---------------------------------------------------------------- helpers

    private TopicProvisioner provisioner(TopicSpec... topics) {
        return new TopicProvisioner(adminClient, new TopicProvisioningProperties(true, 3, 1, List.of(topics)));
    }

    private void givenBrokers(List<Node> nodes) {
        DescribeClusterResult cluster = mock(DescribeClusterResult.class);
        when(cluster.nodes()).thenReturn(ok(nodes));
        when(adminClient.describeCluster()).thenReturn(cluster);
    }

    /** listTopics devuelve los topicos cargados en existingConfigs al momento de la llamada. */
    private void givenExistingTopics() {
        ListTopicsResult list = mock(ListTopicsResult.class);
        when(list.names()).thenAnswer(inv -> ok(Set.copyOf(existingConfigs.keySet())));
        when(adminClient.listTopics()).thenReturn(list);
        when(adminClient.describeConfigs(anyCollection())).thenAnswer(inv -> {
            Collection<ConfigResource> resources = inv.getArgument(0);
            Map<ConfigResource, Config> byResource = new HashMap<>();
            resources.forEach(r -> byResource.put(r, existingConfigs.get(r.name())));
            DescribeConfigsResult result = mock(DescribeConfigsResult.class);
            when(result.all()).thenReturn(ok(byResource));
            return result;
        });
    }

    private void givenCreateOk() {
        CreateTopicsResult result = mock(CreateTopicsResult.class);
        when(result.all()).thenReturn(ok(null));
        when(adminClient.createTopics(anyCollection())).thenReturn(result);
    }

    private void givenAlterOk() {
        AlterConfigsResult result = mock(AlterConfigsResult.class);
        when(result.all()).thenReturn(ok(null));
        when(adminClient.incrementalAlterConfigs(anyMap())).thenReturn(result);
    }

    private static Config shipmentsConfig() {
        return config("cleanup.policy", "delete", "retention.ms", String.valueOf(FIVE_DAYS), "min.insync.replicas", "2");
    }

    private static Config auditConfig(long retentionMs) {
        return config("cleanup.policy", "compact,delete", "retention.ms", String.valueOf(retentionMs),
                "min.insync.replicas", "2", "delete.retention.ms", String.valueOf(ONE_DAY),
                "min.cleanable.dirty.ratio", "0.5");
    }

    private static Config config(String... keyValues) {
        List<ConfigEntry> entries = new java.util.ArrayList<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            entries.add(new ConfigEntry(keyValues[i], keyValues[i + 1]));
        }
        return new Config(entries);
    }

}
