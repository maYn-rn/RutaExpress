package cl.duoc.rutaexpress.shipments.web;

import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * Quien hizo la peticion y desde donde. Lo arma ActorContextFilter a partir de
 * los headers que envia el BFF y queda como atributo de la peticion actual.
 *
 * Fuera de una peticion HTTP (tests, tareas internas) o si faltan los headers
 * se usan los valores por defecto: "system" para id y rol, "unknown" para
 * email, IP y User-Agent.
 */
public record ActorContext(
        String actorId,
        String actorEmail,
        String actorRole,
        String originIp,
        String userAgent
) {

    public static final String REQUEST_ATTRIBUTE = ActorContext.class.getName();

    public static final String SYSTEM = "system";
    public static final String UNKNOWN = "unknown";

    public static final ActorContext SYSTEM_CONTEXT = new ActorContext(SYSTEM, UNKNOWN, SYSTEM, UNKNOWN, UNKNOWN);

    /** Contexto de la peticion en curso, o SYSTEM_CONTEXT si no hay peticion. */
    public static ActorContext current() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return SYSTEM_CONTEXT;
        }
        Object context = attributes.getAttribute(REQUEST_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        return context instanceof ActorContext actor ? actor : SYSTEM_CONTEXT;
    }

}
