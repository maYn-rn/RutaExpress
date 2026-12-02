package cl.duoc.rutaexpress.audit.service;

import cl.duoc.rutaexpress.audit.entity.AuditEntry;
import cl.duoc.rutaexpress.audit.entity.AuditSource;
import cl.duoc.rutaexpress.audit.messaging.kafka.event.AuditEvent;
import cl.duoc.rutaexpress.audit.messaging.kafka.event.AuditEventData;
import cl.duoc.rutaexpress.audit.messaging.kafka.event.EntityType;
import cl.duoc.rutaexpress.audit.messaging.kafka.event.EventType;
import cl.duoc.rutaexpress.audit.messaging.kafka.event.ShipmentEvent;
import cl.duoc.rutaexpress.audit.messaging.kafka.event.ShipmentEventData;
import cl.duoc.rutaexpress.audit.repository.AuditEntryRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Logica de dominio de la auditoria: mapea los eventos de Kafka a AuditEntry y
 * los persiste una sola vez. No sabe nada de Kafka (topicos, offsets, DLT):
 * eso queda en los listeners y en KafkaConsumerConfig.
 *
 * Idempotencia: (source, eventId) es unico. Si el evento ya existe se ignora
 * con un log INFO (no es un error: Kafka entrega "al menos una vez").
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditService {

    /** Actor de los hechos de negocio de shipments.events: no traen usuario. */
    public static final String SYSTEM_ACTOR = "system";
    static final String SHIPMENTS_SERVICE = "ms-rutaexpress-shipments";

    private final AuditEntryRepository repository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public enum Result { STORED, DUPLICATE }

    /** Evento de audit.timeline: trae actor y origen. */
    public Result record(AuditEvent event) {
        AuditEventData data = event.data();
        AuditEventData.Origin origin = data.origin();
        AuditEntry entry = AuditEntry.builder()
                .source(AuditSource.AUDIT_TIMELINE)
                .eventId(event.eventId())
                .type(event.type().name())
                .entityType(data.entityType().name())
                .entityId(data.entityId())
                .action(data.action())
                .actorId(data.actorId())
                .actorEmail(data.actorEmail())
                .actorRole(data.actorRole())
                .originIp(origin != null ? origin.ip() : null)
                .originService(origin != null ? origin.service() : null)
                .details(toJson(data.details()))
                .occurredAt(event.timestamp())
                .receivedAt(Instant.now(clock))
                .build();
        return save(entry);
    }

    /**
     * Evento de shipments.events: hecho de negocio sin usuario, el actor queda
     * como "system" y entityType SHIPMENT. details guarda el antes/despues del
     * estado y la foto del envio.
     */
    public Result record(ShipmentEvent event) {
        ShipmentEventData data = event.data();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("before", data.previousStatus() != null ? Map.of("status", data.previousStatus()) : null);
        details.put("after", Map.of("status", data.status()));
        details.put("shipment", data);

        AuditEntry entry = AuditEntry.builder()
                .source(AuditSource.SHIPMENT_EVENTS)
                .eventId(event.eventId())
                .type(event.type().name())
                .entityType(EntityType.SHIPMENT.name())
                .entityId(String.valueOf(data.shipmentId()))
                .action(event.type() == EventType.SHIPMENT_CREATED ? "CREATE" : "STATUS_CHANGE")
                .actorId(SYSTEM_ACTOR)
                .actorEmail(SYSTEM_ACTOR)
                .actorRole(SYSTEM_ACTOR)
                .originService(SHIPMENTS_SERVICE)
                .details(toJson(details))
                .occurredAt(event.timestamp())
                .receivedAt(Instant.now(clock))
                .build();
        return save(entry);
    }

    private Result save(AuditEntry entry) {
        if (repository.existsBySourceAndEventId(entry.getSource(), entry.getEventId())) {
            return duplicate(entry);
        }
        try {
            // saveAndFlush: la violacion del UNIQUE aparece aqui y no al cerrar la transaccion
            repository.saveAndFlush(entry);
        } catch (DataIntegrityViolationException ex) {
            // Otro hilo lo guardo entre el exists y el insert: el UNIQUE (source, event_id) lo frena
            return duplicate(entry);
        }
        log.info("[AUDIT] Guardado {} {} {}={} | source={} eventId={}", entry.getType(), entry.getAction(),
                entry.getEntityType(), entry.getEntityId(), entry.getSource(), entry.getEventId());
        return Result.STORED;
    }

    private static Result duplicate(AuditEntry entry) {
        log.info("[AUDIT] Evento duplicado ignorado | source={} eventId={} type={}",
                entry.getSource(), entry.getEventId(), entry.getType());
        return Result.DUPLICATE;
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("No se pudo serializar details a JSON", ex);
        }
    }

}
