package cl.duoc.rutaexpress.report.messaging.kafka.listener;

/**
 * El evento se pudo leer como JSON pero no cumple el contrato (falta type,
 * eventId, timestamp, data...). Reintentarlo siempre fallaria igual: el
 * DefaultErrorHandler la marca como NO reintentable y el mensaje va directo
 * a la DLT (<topico>.report.DLT).
 */
public class InvalidEventException extends RuntimeException {

    public InvalidEventException(String message) {
        super(message);
    }

}
