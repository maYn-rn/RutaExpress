package cl.duoc.rutaexpress.kafkaadmin.dto;

import java.util.List;

/**
 * Estado de una particion: broker lider, brokers con replica e ISR (replicas
 * sincronizadas). leader es null si la particion no tiene lider disponible.
 */
public record PartitionInfoResponse(
        int partition,
        Integer leader,
        List<Integer> replicas,
        List<Integer> isr
) {
}
