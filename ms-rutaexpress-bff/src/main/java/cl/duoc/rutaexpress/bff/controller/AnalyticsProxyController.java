package cl.duoc.rutaexpress.bff.controller;

import cl.duoc.rutaexpress.bff.security.AccessRules;
import cl.duoc.rutaexpress.bff.service.NotificationProxyService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Analitica construida por los consumidores Kafka de ms-rutaexpress-notifications
 * (eventos por estado de envio y foto actual del catalogo). Admin u Operador;
 * el Cliente no tiene acceso.
 */
@RestController
@RequestMapping("/api/analytics")
@RequiredArgsConstructor
@PreAuthorize(AccessRules.CAN_VIEW_ANALYTICS)
public class AnalyticsProxyController {

    private final NotificationProxyService notificationProxyService;

    @GetMapping("/shipments")
    public ResponseEntity<String> shipments() {
        return notificationProxyService.getShipmentAnalytics();
    }

    @GetMapping("/catalog")
    public ResponseEntity<String> catalog() {
        return notificationProxyService.getCatalogAnalytics();
    }

}
