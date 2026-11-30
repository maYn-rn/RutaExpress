package cl.duoc.rutaexpress.kafkaadmin.dto;

/**
 * Reglas de validacion para recursos de Kafka.
 */
public final class NamingRules {

    /**
     * Nombres de topico validos para Kafka: letras, numeros, punto, guion y guion
     * bajo (1 a 249 caracteres). No puede empezar con "__", prefijo de los
     * topicos internos (por ejemplo __consumer_offsets).
     */
    public static final String TOPIC_NAME = "^(?!__)[A-Za-z0-9._-]{1,249}$";
    public static final String TOPIC_NAME_MESSAGE =
            "solo puede contener letras, numeros, '.', '-' y '_' (max. 249) y no puede empezar con '__'";

    /** Valores validos de cleanup.policy. */
    public static final String CLEANUP_POLICY = "^(delete|compact|compact,delete|delete,compact)$";
    public static final String CLEANUP_POLICY_MESSAGE =
            "La cleanupPolicy debe ser 'delete', 'compact' o 'compact,delete'";

    private NamingRules() {
    }

}
