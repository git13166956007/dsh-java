package io.github.git13166956007.aster.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class AuthenticationFilterTest {
    @Test
    void allowsAnonymousAdminOnlyWhenNoManagedKeyExists() throws Exception {
        AuthenticationFilter filter = new AuthenticationFilter(new InMemoryApiKeyStore(), false);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/health");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            assertThat(SecurityContext.get()).isNotNull();
            assertThat(SecurityContext.get().userId()).isEqualTo("anonymous");
            assertThat(SecurityContext.get().hasRole("admin")).isTrue();
            response.setStatus(200);
        });

        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void rejectsAnonymousRequestWhenManagedKeyExistsEvenIfNotEnforced() throws Exception {
        ApiKeyStore store = new InMemoryApiKeyStore();
        store.register("managed-key", new Principal("user-1", "tenant-a", Set.of("user")));
        AuthenticationFilter filter = new AuthenticationFilter(store, false);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/health");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> response.setStatus(200));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(SecurityContext.get()).isNull();
    }

    @Test
    void rejectsInvalidKeyWhenEnforced() throws Exception {
        AuthenticationFilter filter = new AuthenticationFilter(new InMemoryApiKeyStore(), true);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/health");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> response.setStatus(200));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(SecurityContext.get()).isNull();
    }
}
