package cl.duoc.rutaexpress.report.service;

import cl.duoc.rutaexpress.report.dto.KpiResponse;
import cl.duoc.rutaexpress.report.dto.TopServicesResponse;
import cl.duoc.rutaexpress.report.entity.ShipmentStatuses;
import cl.duoc.rutaexpress.report.repository.ShipmentFactRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Lado de lectura: calcula los KPIs y el ranking de servicios. Siempre devuelve DTO. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReportQueryService {

    private final ShipmentFactRepository repository;
    private final Clock clock;

    public KpiResponse kpis(ReportRange range) {
        ReportRange.Window window = range.window(clock);

        // Todas las horas de la ventana en 0, luego se suman los envios de cada una
        Map<Instant, Long> perHour = new TreeMap<>();
        for (Instant hour = window.from(); !hour.isAfter(window.to()); hour = hour.plus(1, ChronoUnit.HOURS)) {
            perHour.put(hour, 0L);
        }
        repository.findCreatedAtBetween(window.from(), window.to())
                .forEach(createdAt -> perHour.merge(createdAt.truncatedTo(ChronoUnit.HOURS), 1L, Long::sum));
        List<KpiResponse.HourCount> shipmentsPerHour = new ArrayList<>();
        perHour.forEach((hour, count) -> shipmentsPerHour.add(new KpiResponse.HourCount(hour, count)));

        Map<String, Long> activeByStatus = new LinkedHashMap<>();
        ShipmentStatuses.ACTIVE.forEach(status -> activeByStatus.put(status, 0L));
        repository.countByCurrentStatusIn(ShipmentStatuses.ACTIVE)
                .forEach(row -> activeByStatus.put(row.getStatus(), row.getTotal()));

        return new KpiResponse(range.value(), window.from(), window.to(), shipmentsPerHour,
                repository.averageLeadTimeSecondsDeliveredBetween(window.from(), window.to()),
                activeByStatus,
                repository.countByCreatedAtBetween(window.from(), window.to()));
    }

    public TopServicesResponse topServices(ReportRange range, int limit) {
        ReportRange.Window window = range.window(clock);
        List<TopServicesResponse.ServiceUsage> services = repository
                .topServices(window.from(), window.to(), PageRequest.of(0, limit))
                .stream()
                .map(row -> new TopServicesResponse.ServiceUsage(row.getServiceId(), row.getServiceName(),
                        row.getTotal()))
                .toList();
        return new TopServicesResponse(range.value(), window.from(), window.to(), services);
    }

}
