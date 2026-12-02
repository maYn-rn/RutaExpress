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
 * Reenvia hacia ms-rutaexpress-report (API de solo lectura). Solo Admin.
 *
 * | BFF                                               | report                          |
 * |---------------------------------------------------|---------------------------------|
 * | GET /api/report/kpis?range=last24h                | GET /api/report/kpis?...        |
 * | GET /api/report/top-services?range=last7d&limit=5 | GET /api/report/top-services?...|
 *
 * Cualquier otro metodo -> 405 (ApiExceptionHandler). Servicio caido -> 503.
 */
@RestController
@RequestMapping("/api/report")
@PreAuthorize(AccessRules.CAN_VIEW_REPORTS)
public class ReportProxyController {

    private final ReadOnlyProxy reportProxy;

    public ReportProxyController(@Qualifier("reportProxy") ReadOnlyProxy reportProxy) {
        this.reportProxy = reportProxy;
    }

    @GetMapping("/**")
    public ResponseEntity<String> get(HttpServletRequest request) {
        return reportProxy.forwardGet(request);
    }

}
