package com.cloume.maps.flexibleKanban.realtime;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "kanban.broker.enabled", havingValue = "false", matchIfMissing = true)
public class NoopBrokerClient implements BrokerClient {

    @Override
    public void publish(String exchange, String payload) {
        // no AMQP endpoint configured
    }

    @Override
    public boolean isReady() {
        return false;
    }
}
