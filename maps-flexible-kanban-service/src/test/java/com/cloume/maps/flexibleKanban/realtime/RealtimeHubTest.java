package com.cloume.maps.flexibleKanban.realtime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.cloume.maps.flexibleKanban.security.AccessTokenDenylist;
import com.cloume.maps.flexibleKanban.service.AuthTokenService;
import com.cloume.maps.flexibleKanban.utils.JwtUtil;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;

class RealtimeHubTest {
    @Test
    void logoutRemovesOnlyMatchingStreamsAndShutdownStopsAdmission() {
        var request = new MockHttpServletRequest();
        var jwt = mock(JwtUtil.class);
        var hub = new RealtimeHub(request, jwt, mock(AccessTokenDenylist.class), 0, 3);
        try {
            for (String key : List.of("a", "a", "b")) {
                request.removeHeader("Authorization");
                request.addHeader("Authorization", "Bearer " + key);
                when(jwt.revokeKey(key)).thenReturn(key);
                when(jwt.expirationOf(key)).thenReturn(new Date(System.currentTimeMillis() + 60000));
                hub.join(List.of(), "{}");
            }
            assertEquals(3, hub.size());
            var full = assertThrows(ResponseStatusException.class, () -> hub.join(List.of(), "{}"));
            assertEquals(503, full.getStatusCode().value());
            hub.logout(new AuthTokenService.Revoked("a"));
            assertEquals(1, hub.size());
            hub.shutdown();
            assertEquals(0, hub.size());
            assertThrows(ResponseStatusException.class, () -> hub.join(List.of(), "{}"));
            assertEquals(0, hub.size());
        } finally {
            hub.shutdown();
        }
    }
}
