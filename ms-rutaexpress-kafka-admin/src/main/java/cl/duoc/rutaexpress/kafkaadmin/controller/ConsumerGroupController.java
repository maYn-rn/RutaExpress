package cl.duoc.rutaexpress.kafkaadmin.controller;

import cl.duoc.rutaexpress.kafkaadmin.dto.ConsumerGroupLagResponse;
import cl.duoc.rutaexpress.kafkaadmin.dto.ConsumerGroupSummaryResponse;
import cl.duoc.rutaexpress.kafkaadmin.dto.ResetOffsetsRequest;
import cl.duoc.rutaexpress.kafkaadmin.dto.ResetOffsetsResponse;
import cl.duoc.rutaexpress.kafkaadmin.service.ConsumerGroupService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * API REST para consultar y administrar consumer groups de Kafka.
 *
 * | Metodo | Ruta                                     | Accion                                | Respuesta       |
 * |--------|------------------------------------------|---------------------------------------|-----------------|
 * | GET    | /consumer-groups                         | Listar grupos y su estado             | 200             |
 * | GET    | /consumer-groups/{groupId}               | Lag por particion + lag total         | 200 / 404       |
 * | DELETE | /consumer-groups/{groupId}               | Eliminar el grupo (solo vacio)        | 204 / 404 / 409 |
 * | POST   | /consumer-groups/{groupId}/reset-offsets | {topic, to: earliest|latest} (vacio)  | 200 / 404 / 409 |
 *
 * 409 = el grupo tiene consumidores activos (estado distinto de Empty).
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

    @DeleteMapping("/{groupId}")
    public ResponseEntity<Void> deleteGroup(@PathVariable
                                            @NotBlank(message = "El groupId es obligatorio") String groupId) {
        consumerGroupService.deleteGroup(groupId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{groupId}/reset-offsets")
    public ResetOffsetsResponse resetOffsets(@PathVariable
                                             @NotBlank(message = "El groupId es obligatorio") String groupId,
                                             @Valid @RequestBody ResetOffsetsRequest request) {
        return consumerGroupService.resetOffsets(groupId, request);
    }

}
