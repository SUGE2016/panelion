package com.cloume.maps.view;

import com.google.gson.Gson;

final class BridgeScript {
    private static final Gson JSON = new Gson();
    static String call(String function, String data) {
        return function + "(" + JSON.toJson(data) + ")";
    }
    static String emit(String event, String jsonData) {
        return "if(window._tx && window._tx.__emit) window._tx.__emit(" + JSON.toJson(event) + ", " + jsonData + ");";
    }
}
