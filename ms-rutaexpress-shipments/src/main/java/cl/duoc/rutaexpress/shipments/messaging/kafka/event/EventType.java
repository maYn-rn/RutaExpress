package cl.duoc.rutaexpress.shipments.messaging.kafka.event;

/**
 * Tipos de evento que viajan por Kafka (campo "type" de ShipmentEvent y AuditEvent).
 * Es el mismo catalogo en todos los microservicios: cada uno tiene su copia.
 */
public enum EventType {

    SHIPMENT_CREATED,
    SHIPMENT_STATUS_CHANGED,
    SERVICE_CREATED,
    SERVICE_UPDATED,
    SERVICE_DELETED

}
