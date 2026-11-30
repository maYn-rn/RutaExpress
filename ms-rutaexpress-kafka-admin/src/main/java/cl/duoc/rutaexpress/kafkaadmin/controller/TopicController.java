package cl.duoc.rutaexpress.kafkaadmin.controller;

import cl.duoc.rutaexpress.kafkaadmin.dto.CreateTopicRequest;
import cl.duoc.rutaexpress.kafkaadmin.dto.NamingRules;
import cl.duoc.rutaexpress.kafkaadmin.dto.TopicDetailResponse;
import cl.duoc.rutaexpress.kafkaadmin.dto.TopicSummaryResponse;
import cl.duoc.rutaexpress.kafkaadmin.dto.UpdateConfigRequest;
import cl.duoc.rutaexpress.kafkaadmin.dto.UpdatePartitionsRequest;
import cl.duoc.rutaexpress.kafkaadmin.service.TopicService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * API REST para administrar topicos de Kafka.
 *
 * | Metodo | Ruta                         | Accion                         | Respuesta       |
 * |--------|------------------------------|--------------------------------|-----------------|
 * | GET    | /topics                      | Listar topicos                 | 200             |
 * | GET    | /topics/{name}               | Detalle (particiones, ISR)     | 200 / 404       |
 * | POST   | /topics                      | Crear topico                   | 201 / 400 / 409 |
 * | PUT    | /topics/{name}/partitions    | Aumentar particiones           | 200 / 400 / 404 |
 * | PUT    | /topics/{name}/config        | Cambiar retention / cleanup    | 200 / 400 / 404 |
 * | DELETE | /topics/{name}               | Eliminar topico                | 204 / 404       |
 *
 * Datos invalidos -> 400 con el detalle de cada campo. Cluster caido -> 503.
 */
@Validated
@RestController
@RequestMapping("/topics")
@RequiredArgsConstructor
public class TopicController {

    private final TopicService topicService;

    @GetMapping
    public List<TopicSummaryResponse> listTopics() {
        return topicService.listTopics();
    }

    @GetMapping("/{name}")
    public TopicDetailResponse getTopic(@PathVariable @Pattern(regexp = NamingRules.TOPIC_NAME,
            message = "El nombre del topico " + NamingRules.TOPIC_NAME_MESSAGE) String name) {
        return topicService.getTopic(name);
    }

    @PostMapping
    public ResponseEntity<TopicSummaryResponse> createTopic(@Valid @RequestBody CreateTopicRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(topicService.createTopic(request));
    }

    @PutMapping("/{name}/partitions")
    public TopicSummaryResponse increasePartitions(@PathVariable @Pattern(regexp = NamingRules.TOPIC_NAME,
            message = "El nombre del topico " + NamingRules.TOPIC_NAME_MESSAGE) String name,
                                                   @Valid @RequestBody UpdatePartitionsRequest request) {
        return topicService.increasePartitions(name, request.newPartitionCount());
    }

    @PutMapping("/{name}/config")
    public TopicSummaryResponse updateConfig(@PathVariable @Pattern(regexp = NamingRules.TOPIC_NAME,
            message = "El nombre del topico " + NamingRules.TOPIC_NAME_MESSAGE) String name,
                                             @Valid @RequestBody UpdateConfigRequest request) {
        return topicService.updateConfig(name, request);
    }

    @DeleteMapping("/{name}")
    public ResponseEntity<Void> deleteTopic(@PathVariable @Pattern(regexp = NamingRules.TOPIC_NAME,
            message = "El nombre del topico " + NamingRules.TOPIC_NAME_MESSAGE) String name) {
        topicService.deleteTopic(name);
        return ResponseEntity.noContent().build();
    }

}
