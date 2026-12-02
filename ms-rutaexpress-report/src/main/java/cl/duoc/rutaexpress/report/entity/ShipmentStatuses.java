package cl.duoc.rutaexpress.report.entity;

import java.util.List;
import java.util.Set;

/**
 * Estados de envio tal como los define ms-rutaexpress-shipments (ShipmentStatus).
 *
 * | Estado      | Puede pasar a                    | Final |
 * |-------------|----------------------------------|-------|
 * | CREADO      | ACEPTADO, CANCELADO              | no    |
 * | ACEPTADO    | EN_TRANSITO, CANCELADO           | no    |
 * | EN_TRANSITO | ENTREGADO, FALLIDO, CANCELADO    | no    |
 * | FALLIDO     | EN_TRANSITO, CANCELADO (reintento)| no   |
 * | ENTREGADO   | -                                | si    |
 * | CANCELADO   | -                                | si    |
 */
public final class ShipmentStatuses {

    public static final String DELIVERED = "ENTREGADO";

    /** No finales, en el orden del ciclo de vida (orden de activeByStatus). */
    public static final List<String> ACTIVE = List.of("CREADO", "ACEPTADO", "EN_TRANSITO", "FALLIDO");

    public static final Set<String> FINAL = Set.of(DELIVERED, "CANCELADO");

    private ShipmentStatuses() {
    }

}
