package cl.duoc.rutaexpress.bff.config;

import cl.duoc.rutaexpress.bff.security.ActorHeadersFilter;
import cl.duoc.rutaexpress.bff.service.ReadOnlyProxy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
public class WebClientConfig {

    @Value("${app.services.catalog-url}")
    private String catalogServiceUrl;

    @Value("${app.services.shipments-url}")
    private String shipmentsServiceUrl;

    @Value("${app.services.rabbit-admin-url}")
    private String rabbitAdminServiceUrl;

    @Value("${app.services.notifications-url}")
    private String notificationsServiceUrl;

    @Value("${app.services.kafka-admin-url}")
    private String kafkaAdminServiceUrl;

    @Value("${app.services.audit-url}")
    private String auditServiceUrl;

    @Value("${app.services.report-url}")
    private String reportServiceUrl;

    /** Catalog y shipments auditan quien hizo cada cambio: llevan la identidad del actor. */
    @Bean
    public WebClient catalogWebClient(WebClient.Builder builder) {
        return builder.clone().baseUrl(catalogServiceUrl).filter(new ActorHeadersFilter()).build();
    }

    @Bean
    public WebClient shipmentsWebClient(WebClient.Builder builder) {
        return builder.clone().baseUrl(shipmentsServiceUrl).filter(new ActorHeadersFilter()).build();
    }

    @Bean
    public WebClient rabbitAdminWebClient(WebClient.Builder builder) {
        return builder.clone().baseUrl(rabbitAdminServiceUrl).build();
    }

    @Bean
    public WebClient notificationsWebClient(WebClient.Builder builder) {
        return builder.clone().baseUrl(notificationsServiceUrl).build();
    }

    @Bean
    public WebClient kafkaAdminWebClient(WebClient.Builder builder) {
        return builder.clone().baseUrl(kafkaAdminServiceUrl).build();
    }

    /** /api/audit/** -> ms-rutaexpress-audit (solo GET). */
    @Bean
    public ReadOnlyProxy auditProxy(WebClient.Builder builder) {
        return new ReadOnlyProxy(builder.clone().build(), auditServiceUrl, "de auditoria");
    }

    /** /api/report/** -> ms-rutaexpress-report (solo GET). */
    @Bean
    public ReadOnlyProxy reportProxy(WebClient.Builder builder) {
        return new ReadOnlyProxy(builder.clone().build(), reportServiceUrl, "de reportes");
    }

}
