package com.cloume.maps.flexibleKanban.security;

import com.cloume.maps.flexibleKanban.model.vo.AuthInfoVO;
import com.cloume.maps.flexibleKanban.response.RestResponse;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/** Only use verified internal IDs, server-selected operations and numeric outcome codes. */
@ControllerAdvice
public final class ApiAudit implements ResponseBodyAdvice<RestResponse<?>> {
    private static final Logger AUDIT = LoggerFactory.getLogger("panelion.audit");
    private static final String SUBJECT = ApiAudit.class.getName() + ".subject";
    private static final String CODE = ApiAudit.class.getName() + ".code";

    public static void actor(HttpServletRequest request, String userId) {
        request.setAttribute(SUBJECT, userId);
    }

    static void record(HttpServletRequest request, String id, String category, int status) {
        Object handler = request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE);
        String operation =
                handler instanceof HandlerMethod method
                        ? method.getBeanType().getSimpleName() + "." + method.getMethod().getName()
                        : "-";
        Object actor = request.getAttribute(SUBJECT);
        Object code = request.getAttribute(CODE);
        String client = request.getRemoteAddr();
        AUDIT.info(
                "id={} category={} operation={} client={} actor={} http={} code={}",
                id,
                category,
                operation,
                client.matches("[0-9a-fA-F:.]{1,45}") ? client : "-",
                actor instanceof String user && user.matches("[a-zA-Z0-9_-]{1,64}") ? user : "-",
                status,
                code == null ? "-" : code);
    }

    @Override
    public boolean supports(
            MethodParameter type, Class<? extends HttpMessageConverter<?>> converter) {
        return RestResponse.class.isAssignableFrom(type.getParameterType());
    }

    @Override
    public RestResponse<?> beforeBodyWrite(
            RestResponse<?> body,
            MethodParameter type,
            MediaType contentType,
            Class<? extends HttpMessageConverter<?>> converter,
            ServerHttpRequest request,
            ServerHttpResponse response) {
        if (body != null && request instanceof ServletServerHttpRequest servlet) {
            var http = servlet.getServletRequest();
            http.setAttribute(CODE, body.getCode());
            if (body.getResult() instanceof AuthInfoVO issued) actor(http, issued.getUser_id());
        }
        return body;
    }
}
