package cl.duoc.rutaexpress.kafkaadmin.provisioning;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;

/**
 * Lista declarativa de topicos (app.kafka.provisioning.*) que TopicProvisioner
 * asegura al arrancar.
 *
 * @param enabled         permite desactivar el aprovisionamiento (ej. en tests)
 * @param maxAttempts     intentos de conexion al cluster antes de rendirse
 * @param retryIntervalMs espera entre intentos de conexion
 * @param topics          topicos a crear / reconciliar
 */
@ConfigurationProperties(prefix = "app.kafka.provisioning")
public record TopicProvisioningProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("10") int maxAttempts,
        @DefaultValue("5000") long retryIntervalMs,
        @DefaultValue List<TopicSpec> topics
) {

    /**
     * Cada config en null = no se fija en el topico (queda el default del broker).
     *
     * @param retentionMs            retention.ms
     * @param cleanupPolicy          cleanup.policy (delete | compact | compact,delete)
     * @param minInsyncReplicas      min.insync.replicas
     * @param deleteRetentionMs      delete.retention.ms (cuanto viven los tombstones al compactar)
     * @param minCleanableDirtyRatio min.cleanable.dirty.ratio (como texto, ej. "0.5", para
     *                               compararlo tal cual con lo que devuelve el broker)
     */
    public record TopicSpec(
            String name,
            int partitions,
            short replicationFactor,
            Long retentionMs,
            String cleanupPolicy,
            Integer minInsyncReplicas,
            Long deleteRetentionMs,
            String minCleanableDirtyRatio
    ) {
    }

}
