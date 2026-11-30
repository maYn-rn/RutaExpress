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
     * @param retentionMs   null = no se fija retention.ms (queda el default del broker)
     * @param cleanupPolicy null = no se fija cleanup.policy
     */
    public record TopicSpec(
            String name,
            int partitions,
            short replicationFactor,
            Long retentionMs,
            String cleanupPolicy
    ) {
    }

}
