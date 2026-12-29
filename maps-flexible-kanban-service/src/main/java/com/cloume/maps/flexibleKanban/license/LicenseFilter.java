package com.cloume.maps.flexibleKanban.license;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** Viewer 打开已发布页面时校验许可证。Creator 由 AppAccessGate 按编辑操作校验。 */
@Component
public class LicenseFilter extends OncePerRequestFilter {

    private final LicenseGate gate;

    public LicenseFilter(LicenseGate gate) {
        this.gate = gate;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = path(request);
        if ("GET".equals(request.getMethod()) && "/license".equals(path)) {
            gate.writeStatus(response);
            return;
        }
        if ("GET".equals(request.getMethod())
                && "1".equals(request.getParameter("type"))
                && ("/pages".equals(path) || "/panels".equals(path))) {
            if (!gate.allowOpen(response)) {
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private static String path(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String context = request.getContextPath();
        if (context != null && !context.isEmpty() && uri.startsWith(context)) {
            uri = uri.substring(context.length());
        }
        return uri;
    }
}
