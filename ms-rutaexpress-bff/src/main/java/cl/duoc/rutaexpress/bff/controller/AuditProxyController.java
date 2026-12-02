package cl.duoc.rutaexpress.bff.controller;

import cl.duoc.rutaexpress.bff.security.AccessRules;
import cl.duoc.rutaexpress.bff.service.ReadOnlyProxy;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reenvia hacia ms-rutaexpress-audit (API de solo lectura). Admin o Auditor.
 *
 * | BFF                                            | audit                                  |
 * |------------------------------------------------|----------------------------------------|
 * | GET /api/audit/events?actor=&type=&from=...    | GET /api/audit/events?...              |
 * | GET /api/audit/events/{id}                     | GET /api/audit/events/{id}             |
 * | GET /api/audit/shipments/{id}/timeline         | GET /api/audit/shipments/{id}/timeline |
 *
 * Cualquier otro metodo -> 405 (ApiExceptionHandler). Servicio caido -> 503.
 */
@RestController
@RequestMapping("/api/audit")
@PreAuthorize(AccessRules.CAN_VIEW_AUDIT)
public class AuditProxyController {

    private final ReadOnlyProxy auditProxy;

    public AuditProxyController(@Qualifier("auditProxy") ReadOnlyProxy auditProxy) {
        this.auditProxy = auditProxy;
    }

    @GetMapping("/**")
    public ResponseEntity<String> get(HttpServletRequest request) {
        return auditProxy.forwardGet(request);
    }

}
