package com.cloume.maps.flexibleKanban.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import com.cloume.maps.flexibleKanban.config.KanbanAuthSsoProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

class AuthOidcServiceTest {
    @Test
    void supportsBasicAndPostOnlyClients() {
        for (boolean basic : new boolean[]{true, false}) {
            var properties = new KanbanAuthSsoProperties();
            properties.setClientId("app");
            properties.setClientSecret("test");
            properties.setIssuerUri("https://idp.invalid");
            var service = new AuthOidcService();
            var rest = new RestTemplate();
            ReflectionTestUtils.setField(service, "ssoProperties", properties);
            ReflectionTestUtils.setField(service, "restTemplate", rest);
            var server = MockRestServiceServer.bindTo(rest).build();
            String methods = basic ? "[\"client_secret_basic\",\"client_secret_post\"]"
                    : "[\"client_secret_post\"]";
            server.expect(requestTo("https://idp.invalid/.well-known/openid-configuration"))
                    .andRespond(withSuccess("""
                            {"authorization_endpoint":"https://idp.invalid/authorize",
                             "token_endpoint":"https://idp.invalid/token",
                             "token_endpoint_auth_methods_supported":%s}
                            """.formatted(methods), MediaType.APPLICATION_JSON));
            server.expect(requestTo("https://idp.invalid/token"))
                    .andExpect(request -> {
                        assertEquals(basic ? "Basic YXBwOnRlc3Q=" : null,
                                request.getHeaders().getFirst("Authorization"));
                        var body = ((org.springframework.mock.http.client.MockClientHttpRequest) request)
                                .getBodyAsString();
                        assertEquals(!basic, body.contains("client_secret=test"));
                        assertEquals(!basic, body.contains("client_id=app"));
                        assertTrue(body.contains("code_verifier=verifier"));
                    }).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
            assertTrue(service.authorizationUrl("state", "verifier").contains("scope=openid%20profile&"));
            service.exchangeCode("code", "verifier");
            server.verify();
        }
    }
}
