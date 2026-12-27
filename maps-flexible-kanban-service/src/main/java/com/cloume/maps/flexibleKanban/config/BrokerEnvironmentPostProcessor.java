package com.cloume.maps.flexibleKanban.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * AMQP is a protocol, not a product. Same idea as S3:
 * point at any compatible endpoint, or leave empty and HTTP still works.
 */
public class BrokerEnvironmentPostProcessor implements EnvironmentPostProcessor {

    private static final String RABBIT_AUTO =
            org.springframework.boot.amqp.autoconfigure.RabbitAutoConfiguration.class.getName();

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String url = firstNonBlank(
                environment.getProperty("KANBAN_BROKER_URL"),
                environment.getProperty("kanban.broker.url"));
        Map<String, Object> props = new LinkedHashMap<>();
        if (url == null) {
            props.put("kanban.broker.enabled", "false");
            String exclude = environment.getProperty("spring.autoconfigure.exclude");
            props.put("spring.autoconfigure.exclude",
                    (exclude == null || exclude.isEmpty()) ? RABBIT_AUTO : exclude + "," + RABBIT_AUTO);
        } else {
            props.put("kanban.broker.enabled", "true");
            applyAmqpUrl(url, props);
        }
        environment.getPropertySources().addFirst(new MapPropertySource("kanbanBroker", props));
    }

    static void applyAmqpUrl(String raw, Map<String, Object> props) {
        URI uri = URI.create(raw);
        if (uri.getHost() != null) {
            props.put("spring.rabbitmq.host", uri.getHost());
        }
        if (uri.getPort() > 0) {
            props.put("spring.rabbitmq.port", uri.getPort());
        }
        String userInfo = uri.getUserInfo();
        if (userInfo != null && !userInfo.isEmpty()) {
            int colon = userInfo.indexOf(':');
            if (colon < 0) {
                props.put("spring.rabbitmq.username", userInfo);
            } else {
                props.put("spring.rabbitmq.username", userInfo.substring(0, colon));
                props.put("spring.rabbitmq.password", userInfo.substring(colon + 1));
            }
        }
        String path = uri.getPath();
        if (path != null && path.length() > 1) {
            props.put("spring.rabbitmq.virtual-host", path.startsWith("/") ? path.substring(1) : path);
        }
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.trim().isEmpty()) {
            return a.trim();
        }
        if (b != null && !b.trim().isEmpty()) {
            return b.trim();
        }
        return null;
    }
}
