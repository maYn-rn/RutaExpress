package cl.duoc.rutaexpress.kafkaadmin.support;

import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.internals.KafkaFutureImpl;

/** Futures del AdminClient ya resueltos, para simular respuestas de Kafka sin broker. */
public final class KafkaTestFutures {

    private KafkaTestFutures() {
    }

    public static <T> KafkaFuture<T> ok(T value) {
        return KafkaFuture.completedFuture(value);
    }

    public static <T> KafkaFuture<T> failed(Throwable error) {
        KafkaFutureImpl<T> future = new KafkaFutureImpl<>();
        future.completeExceptionally(error);
        return future;
    }

}
