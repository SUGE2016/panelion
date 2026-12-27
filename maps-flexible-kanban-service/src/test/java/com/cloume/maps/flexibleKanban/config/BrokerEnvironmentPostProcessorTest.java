package com.cloume.maps.flexibleKanban.config;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.amqp.autoconfigure.RabbitAutoConfiguration;
import org.springframework.core.io.support.SpringFactoriesLoader;
import org.springframework.mock.env.MockEnvironment;

class BrokerEnvironmentPostProcessorTest {
    @Test
    void brokerIsOptionalAndExistingExclusionsAreKept() {
        assertTrue(
                SpringFactoriesLoader.loadFactoryNames(
                                EnvironmentPostProcessor.class, getClass().getClassLoader())
                        .contains(BrokerEnvironmentPostProcessor.class.getName()));
        var environment =
                new MockEnvironment().withProperty("spring.autoconfigure.exclude", "example.Other");
        new BrokerEnvironmentPostProcessor().postProcessEnvironment(environment, null);
        assertEquals("false", environment.getProperty("kanban.broker.enabled"));
        assertEquals(
                "example.Other," + RabbitAutoConfiguration.class.getName(),
                environment.getProperty("spring.autoconfigure.exclude"));
    }

    @Test
    void configuredBrokerKeepsAutoConfigurationAndUsesItsEndpoint() {
        var environment =
                new MockEnvironment()
                        .withProperty("KANBAN_BROKER_URL", "amqp://broker.invalid:5678/events");
        new BrokerEnvironmentPostProcessor().postProcessEnvironment(environment, null);
        assertEquals("true", environment.getProperty("kanban.broker.enabled"));
        assertNull(environment.getProperty("spring.autoconfigure.exclude"));
        assertEquals("broker.invalid", environment.getProperty("spring.rabbitmq.host"));
        assertEquals("5678", environment.getProperty("spring.rabbitmq.port"));
        assertEquals("events", environment.getProperty("spring.rabbitmq.virtual-host"));
    }
}
