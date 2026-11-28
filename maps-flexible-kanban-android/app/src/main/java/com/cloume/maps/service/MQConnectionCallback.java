package com.cloume.maps.service;

public interface MQConnectionCallback {
    void onConnectionSuccess();
    void onConnectionFailure(String error);

}
