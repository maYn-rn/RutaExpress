package cl.duoc.rutaexpress.bff.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * UNICO lugar donde el BFF fija la identidad del actor que viaja a los
 * microservicios (shipments y catalog la usan para la auditoria en Kafka).
 *
 * | Header        | Valor                                                       |
 * |---------------|-------------------------------------------------------------|
 * | X-Actor-Id    | claim "oid" del JWT (id del usuario en Azure AD) o "sub"    |
 * | X-Actor-Email | "preferred_username", "upn" o "email" (el primero presente) |
 * | X-Actor-Role  | primer valor de la claim "roles"                            |
 * | X-Origin-Ip   | primer valor de X-Forwarded-For, o la IP remota             |
 *
 * Antifalsificacion: antes de agregarlos se BORRA cualquier X-Actor-* o
 * X-Origin-Ip que traiga la peticion saliente, asi la identidad solo puede
 * salir del JWT ya validado por Spring Security. Los proxies del BFF no
 * reenvian los headers del navegador, pero el filtro no depende de eso.
 *
 * Se ejecuta en el hilo de la peticion HTTP: los proxies hacen block(), que
 * suscribe (y por lo tanto corre este filtro) en ese mismo hilo, donde estan
 * disponibles el SecurityContext y la HttpServletRequest.
 */
public class ActorHeadersFilter implements ExchangeFilterFunction {

    public static final String ACTOR_ID = "X-Actor-Id";
    public static final String ACTOR_EMAIL = "X-Actor-Email";
    public static final String ACTOR_ROLE = "X-Actor-Role";
    public static final String ORIGIN_IP = "X-Origin-Ip";
    static final String FORWARDED_FOR = "X-Forwarded-For";

    @Override
    public Mono<ClientResponse> filter(ClientRequest request, ExchangeFunction next) {
        return next.exchange(ClientRequest.from(request).headers(ActorHeadersFilter::replaceActorHeaders).build());
    }

    static void replaceActorHeaders(HttpHeaders headers) {
        List<String> spoofable = headers.keySet().stream()
                .filter(name -> name.toLowerCase(Locale.ROOT).startsWith("x-actor-")
                        || name.equalsIgnoreCase(ORIGIN_IP))
                .toList();
        spoofable.forEach(headers::remove);

        currentJwt().ifPresent(jwt -> {
            firstNonBlank(jwt.getClaimAsString("oid"), jwt.getSubject())
                    .ifPresent(id -> headers.set(ACTOR_ID, id));
            firstNonBlank(jwt.getClaimAsString("preferred_username"), jwt.getClaimAsString("upn"),
                    jwt.getClaimAsString("email"))
                    .ifPresent(email -> headers.set(ACTOR_EMAIL, email));
            List<String> roles = jwt.hasClaim("roles") ? jwt.getClaimAsStringList("roles") : List.of();
            roles.stream().filter(role -> role != null && !role.isBlank()).findFirst()
                    .ifPresent(role -> headers.set(ACTOR_ROLE, role));
        });
        currentOriginIp().ifPresent(ip -> headers.set(ORIGIN_IP, ip));
    }

    private static Optional<Jwt> currentJwt() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof Jwt jwt
                ? Optional.of(jwt) : Optional.empty();
    }

    /** IP del cliente: primer salto de X-Forwarded-For (si hay proxy/balanceador delante) o la remota. */
    private static Optional<String> currentOriginIp() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return Optional.empty();
        }
        HttpServletRequest request = attributes.getRequest();
        String forwardedFor = request.getHeader(FORWARDED_FOR);
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return firstNonBlank(forwardedFor.split(",")[0]);
        }
        return firstNonBlank(request.getRemoteAddr());
    }

    private static Optional<String> firstNonBlank(String... values) {
        return Stream.of(values)
                .filter(value -> value != null && !value.isBlank())
                .map(String::trim)
                .findFirst();
    }

}
