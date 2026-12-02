package cl.duoc.rutaexpress.report.repository;

import cl.duoc.rutaexpress.report.entity.ProcessedEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedEventRepository extends JpaRepository<ProcessedEvent, String> {
}
