package cl.duoc.rutaexpress.audit.entity;

/** Topico del que proviene una entrada de auditoria. */
public enum AuditSource {

    /** audit.timeline: eventos de auditoria con actor (shipments y catalog). */
    AUDIT_TIMELINE,

    /** shipments.events: hechos de negocio de los envios (actor "system"). */
    SHIPMENT_EVENTS

}
