package cl.duoc.rutaexpress.audit.controller;

import cl.duoc.rutaexpress.audit.dto.AuditEntryResponse;
import cl.duoc.rutaexpress.audit.dto.AuditSearchCriteria;
import cl.duoc.rutaexpress.audit.dto.PageResponse;
import cl.duoc.rutaexpress.audit.entity.AuditSource;
import cl.duoc.rutaexpress.audit.service.AuditQueryService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/**
 * API de SOLO LECTURA de la auditoria. Cualquier POST/PUT/PATCH/DELETE -> 405.
 *
 * | Metodo | Ruta                                       | Descripcion                                   |
 * |--------|--------------------------------------------|-----------------------------------------------|
 * | GET    | /api/audit/events                          | Busqueda paginada, mas reciente primero       |
 * | GET    | /api/audit/events/{id}                     | Una entrada (404 si no existe)                |
 * | GET    | /api/audit/shipments/{shipmentId}/timeline | Historia del envio, mas antiguo primero       |
 *
 * Filtros opcionales de /events: actor (email), type, entityType, entityId,
 * source (AUDIT_TIMELINE | SHIPMENT_EVENTS), from / to (ISO-8601, inclusivos),
 * page (desde 0) y size (1..100, por defecto 20).
 *
 * Seguridad: igual que los demas microservicios, no valida JWT. Es interno y
 * el BFF (que si valida el token) es quien restringira el acceso a los roles
 * Admin / Auditor.
 */
@RestController
@RequestMapping("/api/audit")
@RequiredArgsConstructor
public class AuditController {

    private final AuditQueryService queryService;

    @GetMapping("/events")
    public PageResponse<AuditEntryResponse> search(
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String entityId,
            @RequestParam(required = false) AuditSource source,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "page debe ser >= 0") int page,
            @RequestParam(defaultValue = "20")
            @Min(value = 1, message = "size debe ser >= 1")
            @Max(value = 100, message = "size maximo es 100") int size) {
        AuditSearchCriteria criteria = new AuditSearchCriteria(actor, type, entityType, entityId, source, from, to);
        return queryService.search(criteria, page, size);
    }

    @GetMapping("/events/{id}")
    public AuditEntryResponse findById(@PathVariable Long id) {
        return queryService.findById(id);
    }

    @GetMapping("/shipments/{shipmentId}/timeline")
    public List<AuditEntryResponse> shipmentTimeline(@PathVariable Long shipmentId) {
        return queryService.shipmentTimeline(shipmentId);
    }

}
