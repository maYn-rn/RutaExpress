package cl.duoc.rutaexpress.notifications.kafka.stats;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CatalogSnapshotRepository extends JpaRepository<CatalogSnapshot, String> {
}
