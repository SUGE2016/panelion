package com.cloume.maps.flexibleKanban.security;

import com.cloume.maps.flexibleKanban.dao.UserRepository;
import com.cloume.maps.flexibleKanban.model.UserInfo;
import com.cloume.maps.flexibleKanban.service.AuthTokenService;
import com.cloume.maps.flexibleKanban.utils.JwtUtil;
import com.nimbusds.jwt.JWTClaimsSet;
import java.io.IOException;
import java.util.Date;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Validates a presented bearer token before creating the request's security context. */
@Component
public class JwtRequestFilter extends OncePerRequestFilter {
    private final RequestAttributeSecurityContextRepository requestContext =
            new RequestAttributeSecurityContextRepository();
    private final UserRepository users;
    private final JwtUtil jwt;
    private final AuthTokenService tokens;
    private final CustomAuthenticationEntryPoint entryPoint;

    public JwtRequestFilter(UserRepository users, JwtUtil jwt, AuthTokenService tokens,
                            CustomAuthenticationEntryPoint entryPoint) {
        this.users = users;
        this.jwt = jwt;
        this.tokens = tokens;
        this.entryPoint = entryPoint;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null) {
            chain.doFilter(request, response);
            return;
        }
        if (!header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            reject(request, response);
            return;
        }
        String compact = header.substring(7).trim();
        JWTClaimsSet claims;
        try {
            claims = jwt.parseSigned(compact);
        } catch (IllegalArgumentException invalidToken) {
            reject(request, response);
            return;
        }
        Object purpose = claims.getClaim("purpose");
        if (purpose != null && (!EditorDelegation.PURPOSE.equals(purpose)
                || !"GET".equals(request.getMethod())
                || !(request.getContextPath() + "/api/v2/workflow/targets").equals(request.getRequestURI())
                || tokens.parentRevoked(claims.getClaim("parent")))) {
            reject(request, response);
            return;
        }
        String username = claims.getSubject();
        Date expiry = claims.getExpirationTime();
        if (username == null || username.isBlank() || expiry == null
                || !expiry.after(new Date()) || tokens.isRevoked(compact)) {
            reject(request, response);
            return;
        }
        UserInfo user = users.findByUserName(username);
        if (user == null) {
            reject(request, response);
            return;
        }
        var grants = new java.util.ArrayList<org.springframework.security.core.GrantedAuthority>();
        if ("admin".equals(user.getUserName())) grants.add(new SimpleGrantedAuthority("ADMIN"));
        if (purpose != null && claims.getClaim("editorApps") instanceof java.util.List<?> apps)
            for (Object id : apps) grants.add(new SimpleGrantedAuthority(EditorDelegation.AUTHORITY + id));
        CustomUserDetails principal = new CustomUserDetails(user.getUserName(), user.getPassWord(), grants);
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                principal, null, principal.getAuthorities());
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);
        // Restore the verified identity on MVC async completion without creating an HTTP session.
        ApiAudit.actor(request, user.getId());
        requestContext.saveContext(SecurityContextHolder.getContext(), request, response);
        chain.doFilter(request, response);
    }

    private void reject(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        SecurityContextHolder.clearContext();
        entryPoint.commence(request, response, new BadCredentialsException("Invalid bearer token"));
    }
}
