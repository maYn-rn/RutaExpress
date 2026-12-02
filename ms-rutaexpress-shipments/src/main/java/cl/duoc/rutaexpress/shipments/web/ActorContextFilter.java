package cl.duoc.rutaexpress.shipments.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Lee los headers de actor que envia el BFF y deja un ActorContext en la
 * peticion (ActorContext.current() lo recupera desde cualquier capa).
 *
 * | Header        | Campo      | Si falta  |
 * |---------------|------------|-----------|
 * | X-Actor-Id    | actorId    | "system"  |
 * | X-Actor-Email | actorEmail | "unknown" |
 * | X-Actor-Role  | actorRole  | "system"  |
 * | X-Origin-Ip   | originIp   | "unknown" |
 * | User-Agent    | userAgent  | "unknown" |
 *
 * Estos headers son confiables solo porque el microservicio no se expone
 * directamente: el unico cliente es el BFF, que ya valido el JWT.
 */
@Component
public class ActorContextFilter extends OncePerRequestFilter {

    public static final String ACTOR_ID_HEADER = "X-Actor-Id";
    public static final String ACTOR_EMAIL_HEADER = "X-Actor-Email";
    public static final String ACTOR_ROLE_HEADER = "X-Actor-Role";
    public static final String ORIGIN_IP_HEADER = "X-Origin-Ip";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        ActorContext context = new ActorContext(
                header(request, ACTOR_ID_HEADER, ActorContext.SYSTEM),
                header(request, ACTOR_EMAIL_HEADER, ActorContext.UNKNOWN),
                header(request, ACTOR_ROLE_HEADER, ActorContext.SYSTEM),
                header(request, ORIGIN_IP_HEADER, ActorContext.UNKNOWN),
                header(request, HttpHeaders.USER_AGENT, ActorContext.UNKNOWN));
        request.setAttribute(ActorContext.REQUEST_ATTRIBUTE, context);
        chain.doFilter(request, response);
    }

    private static String header(HttpServletRequest request, String name, String fallback) {
        String value = request.getHeader(name);
        return value == null || value.isBlank() ? fallback : value.trim();
    }

}
