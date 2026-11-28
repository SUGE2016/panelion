package com.cloume.maps.view;

import com.cloume.maps.service.OnJsCallbackListener;

public interface WebViewActionCallback {
    void triggerAndroidBridge(String data);

    void returnIndexView(String data);

    void notifyInform(String data);

    void notifyConfig(String data);


    void emitClientEvent(String event, Object data);

}
