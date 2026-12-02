package cl.duoc.rutaexpress.shipments.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.assertj.core.api.Assertions.assertThat;

class ActorContextFilterTest {

    private final ActorContextFilter filter = new ActorContextFilter();

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void conHeadersDejaElActorDelBffEnLaPeticion() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Actor-Id", "user-1");
        request.addHeader("X-Actor-Email", "ana@rutaexpress.cl");
        request.addHeader("X-Actor-Role", "Operador");
        request.addHeader("X-Origin-Ip", "10.0.0.5");
        request.addHeader("User-Agent", "Mozilla/5.0");
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).as("la cadena continua").isSameAs(request);
        assertThat(request.getAttribute(ActorContext.REQUEST_ATTRIBUTE))
                .isEqualTo(new ActorContext("user-1", "ana@rutaexpress.cl", "Operador", "10.0.0.5", "Mozilla/5.0"));

        // Y queda disponible desde cualquier capa durante la peticion
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        assertThat(ActorContext.current().actorId()).isEqualTo("user-1");
    }

    @Test
    void sinHeadersUsaSystemYUnknown() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertThat(request.getAttribute(ActorContext.REQUEST_ATTRIBUTE))
                .isEqualTo(new ActorContext("system", "unknown", "system", "unknown", "unknown"));
    }

    @Test
    void headersVaciosSeTratanComoAusentes() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Actor-Id", "  ");
        request.addHeader("X-Actor-Email", "");

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        ActorContext context = (ActorContext) request.getAttribute(ActorContext.REQUEST_ATTRIBUTE);
        assertThat(context.actorId()).isEqualTo("system");
        assertThat(context.actorEmail()).isEqualTo("unknown");
    }

    @Test
    void fueraDeUnaPeticionElContextoEsSystem() {
        assertThat(ActorContext.current()).isEqualTo(ActorContext.SYSTEM_CONTEXT);
    }

}
