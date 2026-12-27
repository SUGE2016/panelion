package com.cloume.maps.flexibleKanban.security;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.catalina.util.ExactRateLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

/** Per-instance IP budgets, after the container's trusted-proxy valve and before authentication. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public final class ApiRateFilter extends HttpFilter {
    private final int seconds;
    private final Budget login;
    private final Budget write;
    private final Budget costly;

    public ApiRateFilter(
            @Value("${kanban.limits.seconds:60}") int seconds,
            @Value("${kanban.limits.login:30}") int logins,
            @Value("${kanban.limits.write:300}") int writes,
            @Value("${kanban.limits.costly:600}") int costlyRequests) {
        if (seconds < 1 || seconds > 86400)
            throw new IllegalArgumentException("Invalid rate window");
        this.seconds = seconds;
        login = new Budget("login", logins);
        write = new Budget("write", writes);
        costly = new Budget("costly", costlyRequests);
    }

    private record Budget(String name, int limit, ExactRateLimiter counter) {
        Budget(String name, int limit) {
            this(name, limit, new ExactRateLimiter());
            if (limit < 1) throw new IllegalArgumentException("Invalid " + name + " rate limit");
        }
    }

    @Override
    public void init() {
        for (var bucket : List.of(login, write, costly)) {
            bucket.counter.setDuration(seconds);
            bucket.counter.setRequests(bucket.limit);
            bucket.counter.setFilterConfig(getFilterConfig());
        }
    }

    @Override
    public void destroy() {
        for (var bucket : List.of(login, write, costly)) bucket.counter.destroy();
    }

    private Budget budget(HttpServletRequest request) {
        String path = request.getServletPath();
        return switch (path) {
            case "/auth/login", "/auth/sso/authorize", "/auth/sso/callback" -> login;
            case "/app/package",
                    "/app/publishApp",
                    "/widgets/import",
                    "/widgets/event",
                    "/file",
                    "/workflow",
                    "/handlers",
                    "/realtime/stream" ->
                    costly;
            default -> {
                if (path.startsWith("/widgets/download/")
                        || path.startsWith("/file/")
                        || (path.startsWith("/api/v1/apps/") && path.contains("/attachments"))
                        || path.startsWith("/api/v2/workflow/")
                        || path.startsWith("/workflow/")
                        || path.endsWith("/handlers")) yield costly;
                yield switch (request.getMethod()) {
                    case "POST", "PUT", "PATCH", "DELETE" -> write;
                    default -> null;
                };
            }
        };
    }

    @Override
    protected void doFilter(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (request.getDispatcherType() != DispatcherType.REQUEST
                || "OPTIONS".equals(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }
        var bucket = budget(request);
        if (bucket == null) {
            chain.doFilter(request, response);
            return;
        }
        String id = UUID.randomUUID().toString();
        response.setHeader("X-Request-Id", id);
        boolean finished = false;
        try {
            // Session end and subscription release must remain available even at quota.
            if (!"/auth/logout".equals(request.getServletPath())
                    && !("DELETE".equals(request.getMethod())
                            && request.getServletPath()
                                    .startsWith("/api/v2/workflow/subscriptions/"))
                    && bucket.counter.increment(request.getRemoteAddr()) > bucket.limit) {
                response.setStatus(429);
                response.setContentType("application/json");
                response.setHeader("Retry-After", Integer.toString(seconds));
                response.getWriter().write("{\"code\":429,\"message\":\"Too many requests\"}");
            } else {
                chain.doFilter(request, response);
            }
            finished = true;
        } finally {
            ApiAudit.record(request, id, bucket.name, finished ? response.getStatus() : 500);
        }
    }
}
