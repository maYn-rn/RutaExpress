package cl.duoc.rutaexpress.shipments.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** El servicio del catalogo es opcional en la creacion; si viene, debe ser valido. */
class ShipmentRequestDTOValidationTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();

    @AfterAll
    static void close() {
        FACTORY.close();
    }

    @Test
    void sinServicioEsValido() {
        assertThat(VALIDATOR.validate(request(null, null))).isEmpty();
    }

    @Test
    void conServicioCompletoEsValido() {
        assertThat(VALIDATOR.validate(request(4L, "Express Terrestre"))).isEmpty();
    }

    @Test
    void serviceIdDebeSerPositivo() {
        Set<ConstraintViolation<ShipmentRequestDTO>> violations = VALIDATOR.validate(request(0L, "Express"));

        assertThat(violations).extracting(ConstraintViolation::getMessage)
                .containsExactly("El servicio debe ser un id valido");
    }

    @Test
    void serviceNameNoPuedeSuperar255Caracteres() {
        Set<ConstraintViolation<ShipmentRequestDTO>> violations = VALIDATOR.validate(request(4L, "x".repeat(256)));

        assertThat(violations).extracting(ConstraintViolation::getMessage)
                .containsExactly("El nombre del servicio no puede superar 255 caracteres");
    }

    private static ShipmentRequestDTO request(Long serviceId, String serviceName) {
        return new ShipmentRequestDTO("Santiago", "Valparaiso", new BigDecimal("10"), "Ana", "ana@rutaexpress.cl",
                serviceId, serviceName);
    }

}
