package com.cloume.maps.service;

public interface OnJsCallbackListener {

    void onResult(String result); // result 是 JS 返回的值，如 '"success"' 或 'true'
}
