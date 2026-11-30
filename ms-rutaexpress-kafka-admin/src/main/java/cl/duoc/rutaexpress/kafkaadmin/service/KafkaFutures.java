package cl.duoc.rutaexpress.kafkaadmin.service;

import cl.duoc.rutaexpress.kafkaadmin.exception.KafkaUnavailableException;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.KafkaFuture;

import java.util.concurrent.ExecutionException;

/**
 * Espera el resultado de una llamada del AdminClient y desenvuelve la
 * ExecutionException, para que el servicio y el GlobalExceptionHandler trabajen
 * directo con las excepciones de Kafka (TopicExistsException,
 * UnknownTopicOrPartitionException, TimeoutException, etc).
 */
final class KafkaFutures {

    private KafkaFutures() {
    }

    static <T> T await(KafkaFuture<T> future) {
        try {
            return future.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new KafkaUnavailableException("La operacion con Kafka fue interrumpida");
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof KafkaException kafkaException) {
                throw kafkaException;
            }
            throw new KafkaException(cause);
        }
    }

}
