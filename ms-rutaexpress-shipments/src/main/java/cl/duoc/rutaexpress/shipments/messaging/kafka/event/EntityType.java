package cl.duoc.rutaexpress.shipments.messaging.kafka.event;

/** Entidad auditada en un AuditEvent: un envio (shipments) o un servicio del catalogo (catalog). */
public enum EntityType {

    SHIPMENT,
    SERVICE

}
