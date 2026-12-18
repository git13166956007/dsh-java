package io.github.git13166956007.aster.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class HostHeaderFilterTest {
    @Test
    void allowsConfiguredLocalHostWithAnyPort() throws Exception {
        HostHeaderFilter filter = new HostHeaderFilter(List.of("localhost", "127.0.0.1", "[::1]"));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/health");
        request.addHeader("Host", "LOCALHOST:18080");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> response.setStatus(200));

        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void rejectsExternalHostHeader() throws Exception {
        HostHeaderFilter filter = new HostHeaderFilter(List.of("localhost", "127.0.0.1", "[::1]"));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/health");
        request.addHeader("Host", "attacker.example:18080");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> response.setStatus(200));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).isEqualTo("{\"error\":\"invalid-host\"}");
    }

    @Test
    void missingOrEmptyAllowlistKeepsBackwardCompatibility() throws Exception {
        HostHeaderFilter filter = new HostHeaderFilter(List.of());
        MockHttpServletRequest missing = new MockHttpServletRequest("GET", "/api/v1/health");
        MockHttpServletResponse missingResponse = new MockHttpServletResponse();
        MockHttpServletRequest external = new MockHttpServletRequest("GET", "/api/v1/health");
        external.addHeader("Host", "attacker.example");
        MockHttpServletResponse externalResponse = new MockHttpServletResponse();

        assertThat(filter.enabled()).isFalse();
        filter.doFilter(missing, missingResponse, (req, res) -> missingResponse.setStatus(200));
        filter.doFilter(external, externalResponse, (req, res) -> externalResponse.setStatus(200));

        assertThat(missingResponse.getStatus()).isEqualTo(200);
        assertThat(externalResponse.getStatus()).isEqualTo(200);
    }

    @Test
    void normalizesIpv6HostWithoutStrippingBracketedSegments() throws Exception {
        HostHeaderFilter filter = new HostHeaderFilter(List.of("[::1]"));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/health");
        request.addHeader("Host", "[::1]:18080");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> response.setStatus(200));

        assertThat(response.getStatus()).isEqualTo(200);
    }
}
