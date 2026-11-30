package cl.duoc.rutaexpress.kafkaadmin.exception;

public class InvalidRequestException extends RuntimeException {

    public InvalidRequestException(String message) {
        super(message);
    }

}
