package cl.duoc.rutaexpress.catalog.messaging.kafka.config;

import cl.duoc.rutaexpress.catalog.messaging.kafka.event.AuditEvent;
import cl.duoc.rutaexpress.catalog.messaging.kafka.event.AuditEventData;
import cl.duoc.rutaexpress.catalog.messaging.kafka.event.EntityType;
import cl.duoc.rutaexpress.catalog.messaging.kafka.event.EventType;
import cl.duoc.rutaexpress.catalog.messaging.kafka.event.ShipmentEvent;
import cl.duoc.rutaexpress.catalog.messaging.kafka.event.ShipmentEventData;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.apache.kafka.common.serialization.Serializer;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.support.serializer.JsonDeserializer;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ida y vuelta con los MISMOS serializadores que usan los productores
 * (KafkaConfig) y el deserializador que usaran los consumidores (JsonDeserializer
 * con tipo por defecto y sin headers de tipo).
 */
class KafkaEventSerializationTest {

    private final ObjectMapper reader = new ObjectMapper();

    private static final Instant TIMESTAMP = Instant.parse("2026-12-02T21:31:37.841Z");

    @Test
    void shipmentEventIdaYVueltaSinPerderCampos() throws Exception {
        ShipmentEvent event = new ShipmentEvent(EventType.SHIPMENT_STATUS_CHANGED, "evt-1", TIMESTAMP, "trace-1",
                "shipment-7", new ShipmentEventData(7L, "FALLIDO", "EN_TRANSITO", "Santiago", "Valparaiso",
                new BigDecimal("2.5"), "Ana", "ana@rutaexpress.cl", "Destinatario ausente", 4L, "Express Terrestre"));

        RecordHeaders headers = new RecordHeaders();
        byte[] bytes = this.<ShipmentEvent>serializer().serialize("shipments.events", headers, event);

        assertThat(headers.toArray()).as("sin header __TypeId__ (ADD_TYPE_INFO_HEADERS=false)").isEmpty();
        assertThat(deserializer(ShipmentEvent.class).deserialize("shipments.events", headers, bytes)).isEqualTo(event);

        JsonNode json = reader.readTree(bytes);
        assertThat(json.get("type").asText()).isEqualTo("SHIPMENT_STATUS_CHANGED");
        assertThat(json.get("timestamp").asText()).as("fecha ISO-8601").isEqualTo("2026-12-02T21:31:37.841Z");
        assertThat(json.at("/data/shipmentId").asLong()).isEqualTo(7);
        assertThat(json.at("/data/previousStatus").asText()).isEqualTo("EN_TRANSITO");
    }

    @Test
    void auditEventIdaYVueltaConOrigenYDetalles() throws Exception {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("before", Map.of("status", "CREADO"));
        details.put("after", Map.of("status", "ACEPTADO"));
        AuditEvent event = new AuditEvent(EventType.SHIPMENT_STATUS_CHANGED, "evt-2", TIMESTAMP, "trace-1",
                "shipment-7", new AuditEventData(EntityType.SHIPMENT, "7", AuditEventData.ACTION_STATUS_CHANGE,
                "user-1", "ana@rutaexpress.cl", "Operador",
                new AuditEventData.Origin("10.0.0.5", "Mozilla/5.0", "ms-rutaexpress-catalog"), details));

        RecordHeaders headers = new RecordHeaders();
        byte[] bytes = this.<AuditEvent>serializer().serialize("audit.timeline", headers, event);

        assertThat(headers.toArray()).isEmpty();
        assertThat(deserializer(AuditEvent.class).deserialize("audit.timeline", headers, bytes)).isEqualTo(event);

        JsonNode json = reader.readTree(bytes);
        assertThat(json.at("/data/entityType").asText()).isEqualTo("SHIPMENT");
        assertThat(json.at("/data/origin/ip").asText()).isEqualTo("10.0.0.5");
        assertThat(json.at("/data/origin/service").asText()).isEqualTo("ms-rutaexpress-catalog");
        assertThat(json.at("/data/details/before/status").asText()).isEqualTo("CREADO");
        assertThat(json.at("/data/details/after/status").asText()).isEqualTo("ACEPTADO");
    }

    @Test
    void auditEventDeServicioIdaYVuelta() throws Exception {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("before", Map.of("baseRate", "1000"));
        details.put("after", Map.of("baseRate", "1200"));
        AuditEvent event = new AuditEvent(EventType.SERVICE_UPDATED, "evt-3", TIMESTAMP, "trace-3", "service-4",
                new AuditEventData(EntityType.SERVICE, "4", AuditEventData.ACTION_UPDATE, "user-9",
                        "admin@rutaexpress.cl", "Admin",
                        new AuditEventData.Origin("10.0.0.9", "curl/8", "ms-rutaexpress-catalog"), details));

        RecordHeaders headers = new RecordHeaders();
        byte[] bytes = this.<AuditEvent>serializer().serialize("audit.timeline", headers, event);

        assertThat(headers.toArray()).isEmpty();
        assertThat(deserializer(AuditEvent.class).deserialize("audit.timeline", headers, bytes)).isEqualTo(event);
        JsonNode json = reader.readTree(bytes);
        assertThat(json.get("type").asText()).isEqualTo("SERVICE_UPDATED");
        assertThat(json.at("/data/entityType").asText()).isEqualTo("SERVICE");
        assertThat(json.at("/data/details/after/baseRate").asText()).isEqualTo("1200");
    }

    @Test
    void ignoraCamposDesconocidosDeVersionesNuevasDelProductor() {
        String json = """
                {"type":"SHIPMENT_CREATED","eventId":"e","timestamp":"2026-12-02T21:31:37Z","traceId":"t",
                 "correlationId":"shipment-1","campoNuevo":123,
                 "data":{"shipmentId":1,"status":"CREADO","otroCampoNuevo":"x"}}""";

        ShipmentEvent event = deserializer(ShipmentEvent.class)
                .deserialize("shipments.events", new RecordHeaders(), json.getBytes(StandardCharsets.UTF_8));

        assertThat(event.type()).isEqualTo(EventType.SHIPMENT_CREATED);
        assertThat(event.timestamp()).isEqualTo(Instant.parse("2026-12-02T21:31:37Z"));
        assertThat(event.data().shipmentId()).isEqualTo(1L);
    }

    @Test
    void productorConAcksAllIdempotenciaYLinger() {
        Map<String, Object> props = KafkaConfig.producerProps("b1:29092,b2:29093,b3:29094");

        assertThat(props).containsEntry(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, "b1:29092,b2:29093,b3:29094")
                .containsEntry(ProducerConfig.ACKS_CONFIG, "all")
                .containsEntry(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true)
                .containsEntry(ProducerConfig.LINGER_MS_CONFIG, 5)
                .containsEntry(ProducerConfig.RETRIES_CONFIG, 5)
                .containsEntry(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 30_000);
        // delivery.timeout.ms debe ser >= linger.ms + request.timeout.ms o el productor no arranca
        assertThat((int) props.get(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG))
                .isGreaterThanOrEqualTo((int) props.get(ProducerConfig.LINGER_MS_CONFIG)
                        + (int) props.get(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG));
    }

    /** Igual que hace el KafkaProducer: instancia la clase declarada y le aplica configure(props). */
    @SuppressWarnings("unchecked")
    private <T> Serializer<T> serializer() throws Exception {
        Map<String, Object> props = KafkaConfig.producerProps("localhost:9092");
        Serializer<T> serializer = ((Class<? extends Serializer<T>>) props.get(
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG)).getDeclaredConstructor().newInstance();
        serializer.configure(props, false);
        return serializer;
    }

    private static <T> JsonDeserializer<T> deserializer(Class<T> type) {
        JsonDeserializer<T> deserializer = new JsonDeserializer<>();
        deserializer.configure(Map.of(
                JsonDeserializer.VALUE_DEFAULT_TYPE, type.getName(),
                JsonDeserializer.USE_TYPE_INFO_HEADERS, false,
                JsonDeserializer.TRUSTED_PACKAGES, "cl.duoc.rutaexpress.catalog.messaging.kafka.event"), false);
        return deserializer;
    }

}
