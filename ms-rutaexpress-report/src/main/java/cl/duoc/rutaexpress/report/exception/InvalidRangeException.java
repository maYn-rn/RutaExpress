package cl.duoc.rutaexpress.report.exception;

/** El parametro range no es last24h, last7d ni last30d -> 400. */
public class InvalidRangeException extends RuntimeException {

    public InvalidRangeException(String message) {
        super(message);
    }

}
