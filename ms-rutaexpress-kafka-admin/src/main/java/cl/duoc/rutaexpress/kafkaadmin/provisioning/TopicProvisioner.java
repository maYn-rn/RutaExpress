package cl.duoc.rutaexpress.kafkaadmin.provisioning;

import cl.duoc.rutaexpress.kafkaadmin.provisioning.TopicProvisioningProperties.TopicSpec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.config.TopicConfig;
import org.apache.kafka.common.errors.TopicExistsException;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutionException;

/**
 * Aprovisionamiento declarativo de topicos al arrancar (idempotente).
 *
 * Para cada topico de app.kafka.provisioning.topics:
 *   - si no existe: se crea con particiones, replication factor y configs;
 *   - si ya existe: NO se tocan particiones ni RF; solo se reconcilian las
 *     configs declaradas (retention.ms, cleanup.policy, min.insync.replicas,
 *     delete.retention.ms, min.cleanable.dirty.ratio) con
 *     incrementalAlterConfigs, y solo las que difieren del valor actual.
 *
 * Nunca borra topicos: los que existen en el cluster pero ya no estan
 * declarados (ej. de una version anterior) solo se listan en
 * el log. Borrarlos es una decision manual (kafka-topics --delete o la API).
 *
 * El contenedor puede arrancar antes que los brokers: se reintenta la conexion
 * (maxAttempts x retryIntervalMs) hasta que haya al menos tantos brokers vivos
 * como el mayor replication factor pedido. Cualquier fallo se registra y NO
 * tumba la aplicacion: la API REST sigue disponible.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(TopicProvisioningProperties.class)
public class TopicProvisioner implements ApplicationRunner {

    private final AdminClient adminClient;
    private final TopicProvisioningProperties properties;

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.enabled()) {
            log.info("[PROVISIONING] Deshabilitado (app.kafka.provisioning.enabled=false)");
            return;
        }
        List<TopicSpec> topics = properties.topics();
        if (topics.isEmpty()) {
            log.info("[PROVISIONING] No hay topicos declarados en app.kafka.provisioning.topics");
            return;
        }
        try {
            if (!waitForBrokers(requiredBrokers(topics))) {
                return;
            }
            Set<String> existing = adminClient.listTopics().names().get();
            int failures = 0;
            for (TopicSpec spec : topics) {
                try {
                    provision(spec, existing.contains(spec.name()));
                } catch (Exception ex) {
                    failures++;
                    log.error("[PROVISIONING] Error con el topico '{}': {}", spec.name(), describe(ex));
                }
            }
            logUndeclared(existing, topics);
            log.info("[PROVISIONING] Terminado: {} topicos declarados, {} con error", topics.size(), failures);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("[PROVISIONING] Interrumpido");
        } catch (Exception ex) {
            log.error("[PROVISIONING] Fallo el aprovisionamiento de topicos: {}", describe(ex));
        }
    }

    private void provision(TopicSpec spec, boolean exists) throws InterruptedException, ExecutionException {
        if (!exists) {
            try {
                NewTopic newTopic = new NewTopic(spec.name(), spec.partitions(), spec.replicationFactor())
                        .configs(desiredConfigs(spec));
                adminClient.createTopics(List.of(newTopic)).all().get();
                log.info("[PROVISIONING] Topico CREADO: {} | particiones={} rf={} configs={}",
                        spec.name(), spec.partitions(), spec.replicationFactor(), desiredConfigs(spec));
                return;
            } catch (ExecutionException ex) {
                if (!(ex.getCause() instanceof TopicExistsException)) {
                    throw ex;
                }
                // Otro proceso lo creo entre listTopics y createTopics: se reconcilia como existente
            }
        }
        reconcileConfigs(spec);
    }

    private void reconcileConfigs(TopicSpec spec) throws InterruptedException, ExecutionException {
        Map<String, String> desired = desiredConfigs(spec);
        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, spec.name());
        Config current = adminClient.describeConfigs(List.of(resource)).all().get().get(resource);

        Collection<AlterConfigOp> ops = new ArrayList<>();
        Map<String, String> changes = new LinkedHashMap<>();
        desired.forEach((key, value) -> {
            ConfigEntry entry = current == null ? null : current.get(key);
            String currentValue = entry == null ? null : entry.value();
            if (!Objects.equals(currentValue, value)) {
                ops.add(new AlterConfigOp(new ConfigEntry(key, value), AlterConfigOp.OpType.SET));
                changes.put(key, currentValue + " -> " + value);
            }
        });

        if (ops.isEmpty()) {
            log.info("[PROVISIONING] Topico OMITIDO (ya existe y sus configs coinciden): {}", spec.name());
            return;
        }
        adminClient.incrementalAlterConfigs(Map.of(resource, ops)).all().get();
        log.info("[PROVISIONING] Topico ACTUALIZADO: {} | {} (particiones no se modifican)", spec.name(), changes);
    }

    private static Map<String, String> desiredConfigs(TopicSpec spec) {
        Map<String, String> configs = new LinkedHashMap<>();
        if (spec.retentionMs() != null) {
            configs.put(TopicConfig.RETENTION_MS_CONFIG, spec.retentionMs().toString());
        }
        if (spec.cleanupPolicy() != null && !spec.cleanupPolicy().isBlank()) {
            configs.put(TopicConfig.CLEANUP_POLICY_CONFIG, spec.cleanupPolicy());
        }
        if (spec.minInsyncReplicas() != null) {
            configs.put(TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG, spec.minInsyncReplicas().toString());
        }
        if (spec.deleteRetentionMs() != null) {
            configs.put(TopicConfig.DELETE_RETENTION_MS_CONFIG, spec.deleteRetentionMs().toString());
        }
        if (spec.minCleanableDirtyRatio() != null && !spec.minCleanableDirtyRatio().isBlank()) {
            configs.put(TopicConfig.MIN_CLEANABLE_DIRTY_RATIO_CONFIG, spec.minCleanableDirtyRatio());
        }
        return configs;
    }

    /** Topicos de la aplicacion que existen pero ya no estan declarados: se informan, no se borran. */
    private static void logUndeclared(Set<String> existing, List<TopicSpec> topics) {
        Set<String> declared = new java.util.HashSet<>();
        topics.forEach(spec -> declared.add(spec.name()));
        existing.stream()
                .filter(name -> !name.startsWith("_") && !declared.contains(name))
                .sorted()
                .forEach(name -> log.info("[PROVISIONING] Topico NO DECLARADO (se conserva, no se borra): {}", name));
    }

    private static int requiredBrokers(List<TopicSpec> topics) {
        return topics.stream().mapToInt(TopicSpec::replicationFactor).max().orElse(1);
    }

    /**
     * Espera a que el cluster responda con al menos {@code required} brokers.
     * Crear un topico con RF=3 cuando solo hay 1 broker arriba fallaria con
     * InvalidReplicationFactorException, por eso no basta con "responde".
     */
    private boolean waitForBrokers(int required) throws InterruptedException {
        for (int attempt = 1; attempt <= properties.maxAttempts(); attempt++) {
            try {
                Collection<Node> nodes = adminClient.describeCluster().nodes().get();
                if (nodes.size() >= required) {
                    log.info("[PROVISIONING] Cluster disponible con {} brokers (intento {}/{})",
                            nodes.size(), attempt, properties.maxAttempts());
                    return true;
                }
                log.warn("[PROVISIONING] Intento {}/{}: hay {} brokers, se necesitan {}. Reintento en {} ms",
                        attempt, properties.maxAttempts(), nodes.size(), required, properties.retryIntervalMs());
            } catch (ExecutionException ex) {
                log.warn("[PROVISIONING] Intento {}/{}: Kafka no responde ({}). Reintento en {} ms",
                        attempt, properties.maxAttempts(), describe(ex), properties.retryIntervalMs());
            }
            if (attempt < properties.maxAttempts()) {
                Thread.sleep(properties.retryIntervalMs());
            }
        }
        log.error("[PROVISIONING] Sin cluster Kafka tras {} intentos: no se aprovisionaron topicos. "
                + "La aplicacion sigue arriba; se puede reintentar reiniciando el contenedor.", properties.maxAttempts());
        return false;
    }

    private static String describe(Throwable ex) {
        Throwable cause = ex instanceof ExecutionException && ex.getCause() != null ? ex.getCause() : ex;
        return cause.getClass().getSimpleName() + ": " + cause.getMessage();
    }

}
