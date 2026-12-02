package cl.duoc.rutaexpress.report.dto;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.Instant;
import java.util.List;

/**
 * Servicios del catalogo mas usados por los envios creados en la ventana.
 * Agrupa por serviceId; los envios sin servicio (anteriores a la fase 4) no cuentan.
 * serviceName es el nombre con que se creo el envio (viaja en SHIPMENT_CREATED).
 */
public record TopServicesResponse(
        String range,
        @JsonFormat(shape = JsonFormat.Shape.STRING) Instant from,
        @JsonFormat(shape = JsonFormat.Shape.STRING) Instant to,
        List<ServiceUsage> services
) {

    public record ServiceUsage(Long serviceId, String serviceName, long count) {
    }

}
