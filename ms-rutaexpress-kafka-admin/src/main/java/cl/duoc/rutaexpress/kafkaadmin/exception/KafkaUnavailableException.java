package cl.duoc.rutaexpress.kafkaadmin.exception;

public class KafkaUnavailableException extends RuntimeException {

    public KafkaUnavailableException(String message) {
        super(message);
    }

}
