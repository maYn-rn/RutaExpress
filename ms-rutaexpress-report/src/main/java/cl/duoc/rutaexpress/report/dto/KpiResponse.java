package cl.duoc.rutaexpress.report.dto;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * KPIs de GET /api/report/kpis.
 *
 * @param range                  rango pedido (last24h | last7d | last30d)
 * @param from                   inicio de la ventana (hora en punto, inclusivo)
 * @param to                     fin de la ventana (ahora)
 * @param shipmentsPerHour       envios creados por hora; todas las horas de la ventana, las vacias en 0
 * @param averageLeadTimeSeconds promedio creacion -> entrega de los envios ENTREGADOS en la ventana; null si no hay
 * @param activeByStatus         envios activos HOY por estado no final (CREADO, ACEPTADO, EN_TRANSITO, FALLIDO),
 *                               incluidos los estados en 0. Es una foto actual: no depende del rango.
 * @param totalShipments         envios creados en la ventana
 */
public record KpiResponse(
        String range,
        @JsonFormat(shape = JsonFormat.Shape.STRING) Instant from,
        @JsonFormat(shape = JsonFormat.Shape.STRING) Instant to,
        List<HourCount> shipmentsPerHour,
        Double averageLeadTimeSeconds,
        Map<String, Long> activeByStatus,
        long totalShipments
) {

    public record HourCount(@JsonFormat(shape = JsonFormat.Shape.STRING) Instant hour, long count) {
    }

}
