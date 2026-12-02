package cl.duoc.rutaexpress.report.controller;

import cl.duoc.rutaexpress.report.dto.KpiResponse;
import cl.duoc.rutaexpress.report.dto.TopServicesResponse;
import cl.duoc.rutaexpress.report.service.ReportQueryService;
import cl.duoc.rutaexpress.report.service.ReportRange;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * API de SOLO LECTURA de reportes. Cualquier POST/PUT/PATCH/DELETE -> 405.
 *
 * | Metodo | Ruta                                          | Descripcion                       |
 * |--------|-----------------------------------------------|-----------------------------------|
 * | GET    | /api/report/kpis?range=last24h                | KPIs (default last24h)            |
 * | GET    | /api/report/top-services?range=last7d&limit=5 | Servicios mas usados (default 7d) |
 *
 * range: last24h | last7d | last30d (otro valor -> 400). limit: 1..50.
 * Igual que los demas microservicios no valida JWT: es interno y el BFF
 * restringe el acceso.
 */
@RestController
@RequestMapping("/api/report")
@RequiredArgsConstructor
public class ReportController {

    private final ReportQueryService queryService;

    @GetMapping("/kpis")
    public KpiResponse kpis(@RequestParam(defaultValue = "last24h") String range) {
        return queryService.kpis(ReportRange.parse(range));
    }

    @GetMapping("/top-services")
    public TopServicesResponse topServices(
            @RequestParam(defaultValue = "last7d") String range,
            @RequestParam(defaultValue = "5")
            @Min(value = 1, message = "limit debe ser >= 1")
            @Max(value = 50, message = "limit maximo es 50") int limit) {
        return queryService.topServices(ReportRange.parse(range), limit);
    }

}
