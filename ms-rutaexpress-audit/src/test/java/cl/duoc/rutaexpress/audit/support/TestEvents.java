package cl.duoc.rutaexpress.audit.support;

import cl.duoc.rutaexpress.audit.messaging.kafka.event.AuditEvent;
import cl.duoc.rutaexpress.audit.messaging.kafka.event.AuditEventData;
import cl.duoc.rutaexpress.audit.messaging.kafka.event.EntityType;
import cl.duoc.rutaexpress.audit.messaging.kafka.event.EventType;
import cl.duoc.rutaexpress.audit.messaging.kafka.event.ShipmentEvent;
import cl.duoc.rutaexpress.audit.messaging.kafka.event.ShipmentEventData;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** Eventos de ejemplo validos para los tests. */
public final class TestEvents {

    public static final Instant OCCURRED = Instant.parse("2026-12-02T21:48:19.604Z");

    private TestEvents() {
    }

    public static AuditEvent auditStatusChanged(String eventId) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("before", Map.of("status", "CREADO"));
        details.put("after", Map.of("status", "ACEPTADO"));
        return new AuditEvent(EventType.SHIPMENT_STATUS_CHANGED, eventId, OCCURRED, "trace-1", "shipment-8",
                new AuditEventData(EntityType.SHIPMENT, "8", "STATUS_CHANGE", "u-123", "operador@rutaexpress.cl",
                        "Operador", new AuditEventData.Origin("190.5.10.20", "curl/8", "ms-rutaexpress-shipments"),
                        details));
    }

    public static ShipmentEvent shipmentStatusChanged(String eventId) {
        return new ShipmentEvent(EventType.SHIPMENT_STATUS_CHANGED, eventId, OCCURRED, "trace-1", "shipment-8",
                new ShipmentEventData(8L, "ACEPTADO", "CREADO", "Santiago", "Concepcion", new BigDecimal("3.2"),
                        "Fase Dos", "fase2@example.com", null, 4L, "Express Terrestre"));
    }

    public static ShipmentEvent shipmentCreated(String eventId) {
        return new ShipmentEvent(EventType.SHIPMENT_CREATED, eventId, OCCURRED, "trace-0", "shipment-8",
                new ShipmentEventData(8L, "CREADO", null, "Santiago", "Concepcion", new BigDecimal("3.2"),
                        "Fase Dos", "fase2@example.com", null, 4L, "Express Terrestre"));
    }

}
