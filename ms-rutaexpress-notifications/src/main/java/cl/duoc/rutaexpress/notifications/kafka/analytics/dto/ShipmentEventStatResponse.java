package cl.duoc.rutaexpress.notifications.kafka.analytics.dto;

import java.time.Instant;

public record ShipmentEventStatResponse(String status, long eventCount, Instant lastEventAt) {
}
