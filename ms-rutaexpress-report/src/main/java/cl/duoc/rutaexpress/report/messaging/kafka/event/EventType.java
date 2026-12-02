package cl.duoc.rutaexpress.report.messaging.kafka.event;

/** Tipos de evento de Kafka. Copia local del contrato de shipments/catalog. */
public enum EventType {

    SHIPMENT_CREATED,
    SHIPMENT_STATUS_CHANGED,
    SERVICE_CREATED,
    SERVICE_UPDATED,
    SERVICE_DELETED

}
