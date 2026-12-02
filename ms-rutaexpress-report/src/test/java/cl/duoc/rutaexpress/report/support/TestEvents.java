package cl.duoc.rutaexpress.report.support;

import cl.duoc.rutaexpress.report.messaging.kafka.event.EventType;
import cl.duoc.rutaexpress.report.messaging.kafka.event.ShipmentEvent;
import cl.duoc.rutaexpress.report.messaging.kafka.event.ShipmentEventData;

import java.math.BigDecimal;
import java.time.Instant;

/** Eventos de ejemplo para los tests. */
public final class TestEvents {

    private TestEvents() {
    }

    public static ShipmentEvent created(String eventId, long shipmentId, Long serviceId, String at) {
        return created(eventId, shipmentId, serviceId, serviceId != null ? "Servicio " + serviceId : null, at);
    }

    public static ShipmentEvent created(String eventId, long shipmentId, Long serviceId, String serviceName, String at) {
        return event(EventType.SHIPMENT_CREATED, eventId, shipmentId, "CREADO", null, serviceId, serviceName, at);
    }

    public static ShipmentEvent changed(String eventId, long shipmentId, String previous, String status, String at) {
        return event(EventType.SHIPMENT_STATUS_CHANGED, eventId, shipmentId, status, previous, null, null, at);
    }

    public static ShipmentEvent event(EventType type, String eventId, long shipmentId, String status,
                                      String previous, Long serviceId, String serviceName, String at) {
        return new ShipmentEvent(type, eventId, Instant.parse(at), "trace", "shipment-" + shipmentId,
                new ShipmentEventData(shipmentId, status, previous, "Santiago", "Concepcion", new BigDecimal("2.5"),
                        "Ana", "ana@rutaexpress.cl", null, serviceId, serviceName));
    }

}
