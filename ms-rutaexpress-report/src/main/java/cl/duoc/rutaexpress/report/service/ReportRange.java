package cl.duoc.rutaexpress.report.service;

import cl.duoc.rutaexpress.report.exception.InvalidRangeException;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Rangos de los reportes. Una ventana de N horas cubre las N horas de reloj
 * mas recientes, incluida la actual: last24h a las 14:37 va de 15:00 de ayer a
 * 14:37 de hoy (24 cubos de una hora, el ultimo en curso).
 */
public enum ReportRange {

    LAST_24H("last24h", 24),
    LAST_7D("last7d", 24 * 7),
    LAST_30D("last30d", 24 * 30);

    private final String value;
    private final int hours;

    ReportRange(String value, int hours) {
        this.value = value;
        this.hours = hours;
    }

    public String value() {
        return value;
    }

    public int hours() {
        return hours;
    }

    public Window window(Clock clock) {
        Instant to = Instant.now(clock);
        Instant from = to.truncatedTo(ChronoUnit.HOURS).minus(hours - 1L, ChronoUnit.HOURS);
        return new Window(from, to);
    }

    public static ReportRange parse(String raw) {
        String candidate = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(range -> range.value.equals(candidate))
                .findFirst()
                .orElseThrow(() -> new InvalidRangeException("Rango invalido '" + raw + "'. Valores permitidos: "
                        + Arrays.stream(values()).map(ReportRange::value).collect(Collectors.joining(", "))));
    }

    /** Intervalo inclusivo [from, to]; from siempre cae en una hora en punto. */
    public record Window(Instant from, Instant to) {
    }

}
