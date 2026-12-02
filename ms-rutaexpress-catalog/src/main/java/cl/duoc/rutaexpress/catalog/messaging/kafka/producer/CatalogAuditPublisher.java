package cl.duoc.rutaexpress.catalog.messaging.kafka.producer;

import cl.duoc.rutaexpress.catalog.entity.Service;
import cl.duoc.rutaexpress.catalog.messaging.kafka.config.KafkaConfig.KafkaTopics;
import cl.duoc.rutaexpress.catalog.messaging.kafka.event.AuditEvent;
import cl.duoc.rutaexpress.catalog.messaging.kafka.event.AuditEventData;
import cl.duoc.rutaexpress.catalog.messaging.kafka.event.EntityType;
import cl.duoc.rutaexpress.catalog.messaging.kafka.event.EventType;
import cl.duoc.rutaexpress.catalog.web.ActorContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * PRODUCTOR KAFKA del catalogo: publica un AuditEvent en audit.timeline
 * (key = eventId, entityType SERVICE) por cada alta, modificacion o baja.
 *
 * | Operacion | type            | action | details                         |
 * |-----------|-----------------|--------|---------------------------------|
 * | Crear     | SERVICE_CREATED | CREATE | before = null, after = servicio |
 * | Modificar | SERVICE_UPDATED | UPDATE | before / after: solo lo cambiado|
 * | Eliminar  | SERVICE_DELETED | DELETE | before = servicio, after = null |
 *
 * Un fallo de Kafka NUNCA se propaga: solo se registra con topico, key y eventId.
 */
@Slf4j
@Component
public class CatalogAuditPublisher {

    private final KafkaTemplate<String, AuditEvent> auditTemplate;
    private final KafkaTopics topics;
    private final String serviceName;

    public CatalogAuditPublisher(KafkaTemplate<String, AuditEvent> auditTemplate, KafkaTopics topics,
                                 @Value("${spring.application.name}") String serviceName) {
        this.auditTemplate = auditTemplate;
        this.topics = topics;
        this.serviceName = serviceName;
    }

    public void serviceCreated(Service service) {
        publish(EventType.SERVICE_CREATED, AuditEventData.ACTION_CREATE, service, null, snapshot(service));
    }

    /**
     * @param before foto del servicio ANTES de modificarlo (ver snapshot); en
     *               details solo quedan los campos que realmente cambiaron
     */
    public void serviceUpdated(Map<String, Object> before, Service after) {
        Map<String, Object> now = snapshot(after);
        Map<String, Object> changedBefore = new LinkedHashMap<>();
        Map<String, Object> changedAfter = new LinkedHashMap<>();
        now.forEach((field, value) -> {
            Object previous = before.get(field);
            if (!java.util.Objects.equals(previous, value)) {
                changedBefore.put(field, previous);
                changedAfter.put(field, value);
            }
        });
        publish(EventType.SERVICE_UPDATED, AuditEventData.ACTION_UPDATE, after, changedBefore, changedAfter);
    }

    public void serviceDeleted(Service service) {
        publish(EventType.SERVICE_DELETED, AuditEventData.ACTION_DELETE, service, snapshot(service), null);
    }

    /**
     * Foto de los campos auditables. La tarifa va como texto sin ceros de
     * escala: la base devuelve 1000.00 y el request 1000, y no debe contar
     * como cambio.
     */
    public static Map<String, Object> snapshot(Service service) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("name", service.getNombre());
        values.put("type", service.getTipo());
        values.put("baseRate", service.getTarifaBase() != null
                ? service.getTarifaBase().stripTrailingZeros().toPlainString() : null);
        values.put("totalCapacity", service.getCapacidadTotal());
        values.put("availableCapacity", service.getCapacidadDisponible());
        return values;
    }

    private void publish(EventType type, String action, Service service,
                         Map<String, Object> before, Map<String, Object> after) {
        String serviceId = String.valueOf(service.getId());
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("before", before);
        details.put("after", after);

        ActorContext actor = ActorContext.current();
        AuditEvent event = new AuditEvent(type, UUID.randomUUID().toString(), Instant.now(),
                UUID.randomUUID().toString(), "service-" + serviceId,
                new AuditEventData(EntityType.SERVICE, serviceId, action,
                        actor.actorId(), actor.actorEmail(), actor.actorRole(),
                        new AuditEventData.Origin(actor.originIp(), actor.userAgent(), serviceName),
                        details));
        String topic = topics.auditTimeline();
        String key = event.eventId();
        try {
            auditTemplate.send(topic, key, event).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("[KAFKA] Fallo la entrega de {} | topico={} key={} eventId={} servicio id={} | causa: {}",
                            type, topic, key, event.eventId(), serviceId, ex.getMessage());
                } else {
                    log.info("[KAFKA] {} publicado | topico={} key={} eventId={} servicio id={} | particion={} offset={}",
                            type, topic, key, event.eventId(), serviceId, result.getRecordMetadata().partition(),
                            result.getRecordMetadata().offset());
                }
            });
        } catch (Exception ex) {
            log.error("[KAFKA] No se pudo publicar {} | topico={} key={} eventId={} servicio id={} | causa: {}",
                    type, topic, key, event.eventId(), serviceId, ex.getMessage());
        }
    }

}
