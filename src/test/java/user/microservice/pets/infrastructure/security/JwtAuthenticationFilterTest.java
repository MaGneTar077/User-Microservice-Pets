package user.microservice.pets.infrastructure.security;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import user.microservice.pets.application.services.LogoutService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * shouldNotFilter() decide que rutas de /auth/** quedan excluidas de exigir JWT. Si una ruta
 * devuelve false aqui, la cadena de filtros de Spring Security SI exige autenticacion para
 * ella (ver SecurityConfig: la misma lista de rutas debe estar en .requestMatchers(...).authenticated()).
 */
class JwtAuthenticationFilterTest {

    private final JwtAuthenticationFilter filter =
            new JwtAuthenticationFilter(mock(JwtUtil.class), mock(LogoutService.class));

    private boolean shouldNotFilter(String path) {
        HttpServletRequest request = requestFor(path);
        return filter.shouldNotFilter(request);
    }

    private HttpServletRequest requestFor(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI(path);
        return request;
    }

    @Test
    @DisplayName("/auth/change-password requires authentication (not excluded)")
    void changePasswordShouldRequireAuthentication() throws Exception {
        assertThat(shouldNotFilter("/auth/change-password")).isFalse();
    }

    @Test
    @DisplayName("/auth/context/** requires authentication (not excluded)")
    void contextEndpointsShouldRequireAuthentication() throws Exception {
        assertThat(shouldNotFilter("/auth/context/veterinary/" + java.util.UUID.randomUUID())).isFalse();
        assertThat(shouldNotFilter("/auth/context/user")).isFalse();
    }

    @Test
    @DisplayName("the rest of /auth/** stays public (excluded)")
    void otherAuthEndpointsShouldStayPublic() throws Exception {
        assertThat(shouldNotFilter("/auth/local")).isTrue();
        assertThat(shouldNotFilter("/auth/google")).isTrue();
        assertThat(shouldNotFilter("/auth/refresh")).isTrue();
        assertThat(shouldNotFilter("/auth/logout")).isTrue();
    }
}
