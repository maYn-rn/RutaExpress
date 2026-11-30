package cl.duoc.rutaexpress.kafkaadmin.controller;

import cl.duoc.rutaexpress.kafkaadmin.dto.ConsumerGroupLagResponse;
import cl.duoc.rutaexpress.kafkaadmin.dto.ConsumerGroupSummaryResponse;
import cl.duoc.rutaexpress.kafkaadmin.service.ConsumerGroupService;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * API REST para consultar consumer groups de Kafka.
 *
 * | Metodo | Ruta                         | Accion                               | Respuesta |
 * |--------|------------------------------|--------------------------------------|-----------|
 * | GET    | /consumer-groups             | Listar grupos y su estado            | 200       |
 * | GET    | /consumer-groups/{groupId}   | Lag por particion + lag total        | 200 / 404 |
 *
 * Cluster caido -> 503.
 */
@Validated
@RestController
@RequestMapping("/consumer-groups")
@RequiredArgsConstructor
public class ConsumerGroupController {

    private final ConsumerGroupService consumerGroupService;

    @GetMapping
    public List<ConsumerGroupSummaryResponse> listGroups() {
        return consumerGroupService.listGroups();
    }

    @GetMapping("/{groupId}")
    public ConsumerGroupLagResponse getGroupLag(@PathVariable
                                                @NotBlank(message = "El groupId es obligatorio") String groupId) {
        return consumerGroupService.getGroupLag(groupId);
    }

}
