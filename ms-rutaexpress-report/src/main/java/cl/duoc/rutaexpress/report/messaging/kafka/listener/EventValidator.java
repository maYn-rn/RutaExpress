package cl.duoc.rutaexpress.report.messaging.kafka.listener;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.Set;
import java.util.stream.Collectors;

/** Valida un evento recibido con jakarta validation; si no cumple, lanza InvalidEventException. */
@Component
@RequiredArgsConstructor
public class EventValidator {

    private final Validator validator;

    public <T> T validate(T event, String topic) {
        if (event == null) {
            throw new InvalidEventException("Mensaje sin valor (null) en " + topic);
        }
        Set<ConstraintViolation<T>> violations = validator.validate(event);
        if (!violations.isEmpty()) {
            String detail = violations.stream()
                    .map(ConstraintViolation::getMessage)
                    .sorted(Comparator.naturalOrder())
                    .collect(Collectors.joining(", "));
            throw new InvalidEventException("Evento invalido en " + topic + ": " + detail);
        }
        return event;
    }

}
