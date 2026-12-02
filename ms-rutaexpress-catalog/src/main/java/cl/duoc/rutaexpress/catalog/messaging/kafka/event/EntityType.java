package cl.duoc.rutaexpress.catalog.messaging.kafka.event;

/** Entidad auditada en un AuditEvent: un envio (shipments) o un servicio del catalogo (catalog). */
public enum EntityType {

    SHIPMENT,
    SERVICE

}
