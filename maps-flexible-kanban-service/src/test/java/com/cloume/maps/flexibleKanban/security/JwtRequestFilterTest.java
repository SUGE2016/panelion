package com.cloume.maps.flexibleKanban.security;

import com.cloume.maps.flexibleKanban.dao.UserRepository;
import com.cloume.maps.flexibleKanban.model.UserInfo;
import com.cloume.maps.flexibleKanban.service.AuthTokenService;
import com.cloume.maps.flexibleKanban.utils.JwtUtil;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import java.util.Date;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JwtRequestFilterTest {
    private final UserRepository users = mock(UserRepository.class);
    private final JwtUtil jwt = mock(JwtUtil.class);
    private final AuthTokenService tokens = mock(AuthTokenService.class);
    private final FilterChain chain = mock(FilterChain.class);
    private final JwtRequestFilter filter = new JwtRequestFilter(users, jwt, tokens,
            new CustomAuthenticationEntryPoint());
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @AfterEach void clearContext() { SecurityContextHolder.clearContext(); }

    private Claims validClaims() {
        request.addHeader("Authorization", "Bearer test");
        Claims claims = Jwts.claims().setSubject("admin").setExpiration(new Date(System.currentTimeMillis() + 60000));
        when(jwt.parseSigned("test")).thenReturn(claims);
        return claims;
    }

    private void rejects() throws Exception {
        filter.doFilterInternal(request, response, chain);
        assertEquals(401, response.getStatus());
        assertTrue(response.getContentType().startsWith("application/json"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verifyNoInteractions(chain);
    }

    @Test void missingHeaderLeavesAuthorizationToSecurityRules() throws Exception {
        filter.doFilterInternal(request, response, chain);
        verify(chain).doFilter(request, response);
        verifyNoInteractions(jwt, users, tokens);
    }
    @Test void malformedTokenReturnsJsonUnauthorized() throws Exception {
        request.addHeader("Authorization", "Bearer broken");
        when(jwt.parseSigned("broken")).thenThrow(new MalformedJwtException("invalid"));
        rejects();
    }
    @Test void unsupportedSchemeIsRejected() throws Exception {
        request.addHeader("Authorization", "Basic ignored");
        rejects();
    }
    @Test void expiredTokenIsRejected() throws Exception {
        validClaims().setExpiration(new Date(0));
        rejects();
    }
    @Test void tokenWithoutExpirationIsRejected() throws Exception {
        validClaims().setExpiration(null);
        rejects();
    }
    @Test void revokedTokenIsRejected() throws Exception {
        validClaims();
        when(tokens.isRevoked("test")).thenReturn(true);
        rejects();
    }
    @Test void deletedUserIsRejected() throws Exception {
        validClaims();
        rejects();
    }
    @Test void validUserReachesController() throws Exception {
        validClaims();
        UserInfo user = new UserInfo();
        user.setUserName("admin");
        user.setPassWord("unused");
        when(users.findByUserName("admin")).thenReturn(user);
        filter.doFilterInternal(request, response, chain);
        assertEquals("admin", SecurityContextHolder.getContext().getAuthentication().getName());
        verify(chain).doFilter(request, response);
    }
    @Test void databaseFailureIsNotMisreportedAsBadCredentials() {
        validClaims();
        when(tokens.isRevoked("test")).thenThrow(new IllegalStateException("database unavailable"));
        assertThrows(IllegalStateException.class, () -> filter.doFilterInternal(request, response, chain));
    }
}
