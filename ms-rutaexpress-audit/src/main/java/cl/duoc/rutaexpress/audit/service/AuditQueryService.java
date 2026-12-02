package cl.duoc.rutaexpress.audit.service;

import cl.duoc.rutaexpress.audit.dto.AuditEntryResponse;
import cl.duoc.rutaexpress.audit.dto.AuditSearchCriteria;
import cl.duoc.rutaexpress.audit.dto.PageResponse;
import cl.duoc.rutaexpress.audit.entity.AuditEntry;
import cl.duoc.rutaexpress.audit.exception.ResourceNotFoundException;
import cl.duoc.rutaexpress.audit.messaging.kafka.event.EntityType;
import cl.duoc.rutaexpress.audit.repository.AuditEntryRepository;
import cl.duoc.rutaexpress.audit.repository.AuditEntrySpecifications;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Lado de lectura de la API: siempre devuelve DTO, nunca la entidad. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuditQueryService {

    /** Lo mas reciente primero; id como desempate para un orden estable entre paginas. */
    static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("occurredAt"), Sort.Order.desc("id"));

    private final AuditEntryRepository repository;

    public PageResponse<AuditEntryResponse> search(AuditSearchCriteria criteria, int page, int size) {
        return PageResponse.from(repository
                .findAll(AuditEntrySpecifications.matching(criteria), PageRequest.of(page, size, NEWEST_FIRST))
                .map(AuditEntryResponse::from));
    }

    public AuditEntryResponse findById(Long id) {
        return repository.findById(id)
                .map(AuditEntryResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Entrada de auditoria no encontrada con id: " + id));
    }

    /** Linea de tiempo del envio (ambas fuentes), de lo mas antiguo a lo mas reciente. */
    public List<AuditEntryResponse> shipmentTimeline(Long shipmentId) {
        List<AuditEntry> entries = repository.findByEntityTypeAndEntityIdOrderByOccurredAtAscIdAsc(
                EntityType.SHIPMENT.name(), String.valueOf(shipmentId));
        return entries.stream().map(AuditEntryResponse::from).toList();
    }

}
