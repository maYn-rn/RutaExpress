package cl.duoc.rutaexpress.bff.controller;

import cl.duoc.rutaexpress.bff.security.AccessRules;
import cl.duoc.rutaexpress.bff.service.KafkaAdminProxyService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reenvia hacia ms-rutaexpress-kafka-admin. Solo el rol Admin puede
 * administrar topicos y consultar consumer groups; la validacion de datos la
 * hace el microservicio administrador.
 *
 * | BFF                                         | kafka-admin                 |
 * |---------------------------------------------|-----------------------------|
 * | GET    /api/admin/kafka/topics              | GET    /topics              |
 * | GET    /api/admin/kafka/topics/{name}       | GET    /topics/{name}       |
 * | POST   /api/admin/kafka/topics              | POST   /topics              |
 * | PUT    /api/admin/kafka/topics/{n}/partitions | PUT  /topics/{n}/partitions |
 * | PUT    /api/admin/kafka/topics/{n}/config   | PUT    /topics/{n}/config   |
 * | DELETE /api/admin/kafka/topics/{name}       | DELETE /topics/{name}       |
 * | GET    /api/admin/kafka/consumer-groups     | GET    /consumer-groups     |
 * | GET    /api/admin/kafka/consumer-groups/{g} | GET    /consumer-groups/{g} |
 */
@RestController
@RequestMapping("/api/admin/kafka")
@RequiredArgsConstructor
@PreAuthorize(AccessRules.CAN_ADMINISTER_KAFKA)
public class KafkaAdminProxyController {

    private final KafkaAdminProxyService kafkaAdminProxyService;

    @GetMapping("/topics")
    public ResponseEntity<String> listTopics() {
        return kafkaAdminProxyService.listTopics();
    }

    @GetMapping("/topics/{name}")
    public ResponseEntity<String> getTopic(@PathVariable String name) {
        return kafkaAdminProxyService.getTopic(name);
    }

    @PostMapping("/topics")
    public ResponseEntity<String> createTopic(@RequestBody String body) {
        return kafkaAdminProxyService.createTopic(body);
    }

    @PutMapping("/topics/{name}/partitions")
    public ResponseEntity<String> updatePartitions(@PathVariable String name, @RequestBody String body) {
        return kafkaAdminProxyService.updatePartitions(name, body);
    }

    @PutMapping("/topics/{name}/config")
    public ResponseEntity<String> updateConfig(@PathVariable String name, @RequestBody String body) {
        return kafkaAdminProxyService.updateConfig(name, body);
    }

    @DeleteMapping("/topics/{name}")
    public ResponseEntity<String> deleteTopic(@PathVariable String name) {
        return kafkaAdminProxyService.deleteTopic(name);
    }

    @GetMapping("/consumer-groups")
    public ResponseEntity<String> listConsumerGroups() {
        return kafkaAdminProxyService.listConsumerGroups();
    }

    @GetMapping("/consumer-groups/{groupId}")
    public ResponseEntity<String> getConsumerGroupLag(@PathVariable String groupId) {
        return kafkaAdminProxyService.getConsumerGroupLag(groupId);
    }

}
