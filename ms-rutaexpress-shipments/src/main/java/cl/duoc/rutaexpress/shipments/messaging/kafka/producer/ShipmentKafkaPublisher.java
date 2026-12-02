package cl.duoc.rutaexpress.shipments.messaging.kafka.producer;

import cl.duoc.rutaexpress.shipments.entity.Shipment;
import cl.duoc.rutaexpress.shipments.entity.ShipmentStatus;
import cl.duoc.rutaexpress.shipments.messaging.kafka.config.KafkaConfig.KafkaTopics;
import cl.duoc.rutaexpress.shipments.messaging.kafka.event.AuditEvent;
import cl.duoc.rutaexpress.shipments.messaging.kafka.event.AuditEventData;
import cl.duoc.rutaexpress.shipments.messaging.kafka.event.EntityType;
import cl.duoc.rutaexpress.shipments.messaging.kafka.event.EventType;
import cl.duoc.rutaexpress.shipments.messaging.kafka.event.ShipmentEvent;
import cl.duoc.rutaexpress.shipments.messaging.kafka.event.ShipmentEventData;
import cl.duoc.rutaexpress.shipments.web.ActorContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * PRODUCTOR KAFKA de shipments. Por cada operacion sobre un envio publica:
 *
 * | Operacion        | Topico           | Key        | Evento                                   |
 * |------------------|------------------|------------|------------------------------------------|
 * | Crear envio      | shipments.events | shipmentId | ShipmentEvent SHIPMENT_CREATED           |
 * | Crear envio      | audit.timeline   | eventId    | AuditEvent SHIPMENT_CREATED / CREATE     |
 * | Cambio de estado | shipments.events | shipmentId | ShipmentEvent SHIPMENT_STATUS_CHANGED    |
 * | Cambio de estado | audit.timeline   | eventId    | AuditEvent SHIPMENT_STATUS_CHANGED / ... |
 *
 * Ambos eventos de una operacion comparten traceId. Kafka es un canal
 * adicional a RabbitMQ: un fallo NUNCA se propaga al llamador (ni rompe la
 * respuesta HTTP ni el flujo RabbitMQ). Los errores inmediatos (ej. Kafka no
 * responde en max.block.ms) y los asincronos (el broker rechaza o vence
 * delivery.timeout.ms) se registran con topico, key y eventId.
 */
@Slf4j
@Component
public class ShipmentKafkaPublisher {

    private final KafkaTemplate<String, ShipmentEvent> shipmentTemplate;
    private final KafkaTemplate<String, AuditEvent> auditTemplate;
    private final KafkaTopics topics;
    private final String serviceName;

    public ShipmentKafkaPublisher(KafkaTemplate<String, ShipmentEvent> shipmentTemplate,
                                  KafkaTemplate<String, AuditEvent> auditTemplate,
                                  KafkaTopics topics,
                                  @Value("${spring.application.name}") String serviceName) {
        this.shipmentTemplate = shipmentTemplate;
        this.auditTemplate = auditTemplate;
        this.topics = topics;
        this.serviceName = serviceName;
    }

    public void shipmentCreated(Shipment shipment) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("before", null);
        details.put("after", snapshot(shipment));
        publish(EventType.SHIPMENT_CREATED, AuditEventData.ACTION_CREATE, shipment, null, null, details);
    }

    public void shipmentStatusChanged(Shipment shipment, ShipmentStatus previousStatus, String reason) {
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("status", previousStatus != null ? previousStatus.name() : null);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", shipment.getEstado().name());
        if (reason != null && !reason.isBlank()) {
            after.put("reason", reason);
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("before", before);
        details.put("after", after);
        publish(EventType.SHIPMENT_STATUS_CHANGED, AuditEventData.ACTION_STATUS_CHANGE, shipment,
                previousStatus, reason, details);
    }

    private void publish(EventType type, String action, Shipment shipment, ShipmentStatus previousStatus,
                         String reason, Map<String, Object> details) {
        String traceId = UUID.randomUUID().toString();
        String shipmentId = String.valueOf(shipment.getId());
        String correlationId = "shipment-" + shipmentId;

        ShipmentEvent event = new ShipmentEvent(type, UUID.randomUUID().toString(), Instant.now(), traceId,
                correlationId, toData(shipment, previousStatus, reason));
        send(shipmentTemplate, topics.shipmentsEvents(), shipmentId, event.eventId(), type, event);

        ActorContext actor = ActorContext.current();
        AuditEvent audit = new AuditEvent(type, UUID.randomUUID().toString(), Instant.now(), traceId, correlationId,
                new AuditEventData(EntityType.SHIPMENT, shipmentId, action,
                        actor.actorId(), actor.actorEmail(), actor.actorRole(),
                        new AuditEventData.Origin(actor.originIp(), actor.userAgent(), serviceName),
                        details));
        send(auditTemplate, topics.auditTimeline(), audit.eventId(), audit.eventId(), type, audit);
    }

    /** Envia sin lanzar nunca: Kafka no debe afectar la operacion de negocio. */
    private <T> void send(KafkaTemplate<String, T> template, String topic, String key, String eventId,
                          EventType type, T value) {
        try {
            template.send(topic, key, value).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("[KAFKA] Fallo la entrega de {} | topico={} key={} eventId={} | causa: {}",
                            type, topic, key, eventId, ex.getMessage());
                } else {
                    log.info("[KAFKA] {} publicado | topico={} key={} eventId={} | particion={} offset={}",
                            type, topic, key, eventId, result.getRecordMetadata().partition(),
                            result.getRecordMetadata().offset());
                }
            });
        } catch (Exception ex) {
            log.error("[KAFKA] No se pudo publicar {} | topico={} key={} eventId={} | causa: {}",
                    type, topic, key, eventId, ex.getMessage());
        }
    }

    private static ShipmentEventData toData(Shipment shipment, ShipmentStatus previousStatus, String reason) {
        return new ShipmentEventData(
                shipment.getId(),
                shipment.getEstado().name(),
                previousStatus != null ? previousStatus.name() : null,
                shipment.getOrigen(),
                shipment.getDestino(),
                shipment.getPesoKg(),
                shipment.getClienteNombre(),
                shipment.getClienteEmail(),
                reason,
                shipment.getServiceId(),
                shipment.getServiceName());
    }

    /** Foto del envio recien creado para details.after (valores como texto: JSON estable). */
    private static Map<String, Object> snapshot(Shipment shipment) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("status", shipment.getEstado().name());
        values.put("origin", shipment.getOrigen());
        values.put("destination", shipment.getDestino());
        values.put("weightKg", shipment.getPesoKg() != null ? shipment.getPesoKg().toPlainString() : null);
        values.put("customerName", shipment.getClienteNombre());
        values.put("customerEmail", shipment.getClienteEmail());
        values.put("serviceId", shipment.getServiceId());
        values.put("serviceName", shipment.getServiceName());
        return values;
    }

}
