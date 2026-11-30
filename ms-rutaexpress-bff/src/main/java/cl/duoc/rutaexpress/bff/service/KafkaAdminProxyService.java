package cl.duoc.rutaexpress.bff.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;

/**
 * Reenvia hacia ms-rutaexpress-kafka-admin. El BFF expone /api/admin/kafka/...
 * y el microservicio atiende directamente en /topics y /consumer-groups.
 */
@Service
@RequiredArgsConstructor
public class KafkaAdminProxyService {

    private final WebClient kafkaAdminWebClient;

    public ResponseEntity<String> listTopics() {
        return forward(HttpMethod.GET, "/topics", null);
    }

    public ResponseEntity<String> getTopic(String name) {
        return forward(HttpMethod.GET, "/topics/{name}", null, name);
    }

    public ResponseEntity<String> createTopic(String body) {
        return forward(HttpMethod.POST, "/topics", body);
    }

    public ResponseEntity<String> updatePartitions(String name, String body) {
        return forward(HttpMethod.PUT, "/topics/{name}/partitions", body, name);
    }

    public ResponseEntity<String> updateConfig(String name, String body) {
        return forward(HttpMethod.PUT, "/topics/{name}/config", body, name);
    }

    public ResponseEntity<String> deleteTopic(String name) {
        return forward(HttpMethod.DELETE, "/topics/{name}", null, name);
    }

    public ResponseEntity<String> listConsumerGroups() {
        return forward(HttpMethod.GET, "/consumer-groups", null);
    }

    public ResponseEntity<String> getConsumerGroupLag(String groupId) {
        return forward(HttpMethod.GET, "/consumer-groups/{groupId}", null, groupId);
    }

    private ResponseEntity<String> forward(HttpMethod method, String uri, String body, Object... uriVariables) {
        WebClient.RequestBodySpec requestSpec = kafkaAdminWebClient.method(method).uri(uri, uriVariables);
        WebClient.RequestHeadersSpec<?> headersSpec = (body != null)
                ? requestSpec.contentType(MediaType.APPLICATION_JSON).bodyValue(body)
                : requestSpec;

        try {
            return headersSpec.retrieve().toEntity(String.class).block();
        } catch (WebClientResponseException ex) {
            return ResponseEntity.status(ex.getStatusCode())
                    .headers(ex.getHeaders())
                    .body(ex.getResponseBodyAsString());
        } catch (WebClientRequestException ex) {
            return ProxyErrors.serviceUnavailable("de administracion de Kafka");
        }
    }

}
