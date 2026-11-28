package com.cloume.maps.flexibleKanban.realtime;

/**
 * Process-local broker. The browser never talks to this.
 */
public interface BrokerClient {

    void publish(String exchange, String payload);

    boolean isReady();
}
