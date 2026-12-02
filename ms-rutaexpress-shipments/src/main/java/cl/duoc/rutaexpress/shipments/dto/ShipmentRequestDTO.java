package cl.duoc.rutaexpress.shipments.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * No incluye el estado: el backend siempre crea el envio en CREADO, sin
 * importar lo que el cliente envie.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShipmentRequestDTO {

    @NotBlank(message = "El origen es obligatorio")
    private String origen;

    @NotBlank(message = "El destino es obligatorio")
    private String destino;

    @NotNull(message = "El peso es obligatorio")
    @Positive(message = "El peso debe ser mayor a 0")
    private BigDecimal pesoKg;

    @NotBlank(message = "El nombre del cliente es obligatorio")
    private String clienteNombre;

    @NotBlank(message = "El email del cliente es obligatorio")
    @Email(message = "El email del cliente no es valido")
    private String clienteEmail;

    /** Id del servicio del catalogo (opcional). */
    @Positive(message = "El servicio debe ser un id valido")
    private Long serviceId;

    /** Nombre del servicio elegido (opcional; el frontend lo toma de /api/catalog/services). */
    @Size(max = 255, message = "El nombre del servicio no puede superar 255 caracteres")
    private String serviceName;

}
