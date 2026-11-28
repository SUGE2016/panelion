package com.cloume.maps.view;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import java.util.Collections;
import android.webkit.WebView;

import com.cloume.maps.common.Constants;
import com.cloume.maps.repository.UrlStorageManager;
import com.cloume.maps.service.OnJsCallbackListener;
import com.cloume.maps.utils.DeviceUtil;
import com.google.gson.Gson;

import org.json.JSONException;
import org.json.JSONObject;

public class AndroidBridge {
    private WebView webView;
    private Context context;

    private String bridgeOrigin;
    private boolean txInjected = false;   // 防止重复注入
    private UrlStorageManager urlStorageManager;

    public AndroidBridge(Context context, WebView webView) {
        this.context = context;
        this.webView = webView;
        urlStorageManager = new UrlStorageManager(context);
        configureBridge();
    }

    /**
     * 注入 window._tx 对象（纯JS实现）
     * 必须在页面加载完成后调用（例如 onPageFinished）
     */
    private void configureBridge() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return;
        String origin = UrlPolicy.origin(urlStorageManager.getSavedUrl());
        if (java.util.Objects.equals(origin, bridgeOrigin)) return;
        if (bridgeOrigin != null) WebViewCompat.removeWebMessageListener(webView, "__kanbanNative");
        bridgeOrigin = origin;
        if (origin == null) return;
        WebViewCompat.addWebMessageListener(webView, "__kanbanNative", Collections.singleton(origin),
                (view, message, sourceOrigin, isMainFrame, reply) -> {
                    if (!UrlPolicy.acceptsBridge(urlStorageManager.getSavedUrl(), view.getUrl(),
                            sourceOrigin.toString(), isMainFrame)) return;
                    if (message.getType() != androidx.webkit.WebMessageCompat.TYPE_STRING) return;
                    String raw = message.getData();
                    if (raw == null || raw.length() > 65536) return;
                    try {
                        JSONObject input = new JSONObject(raw);
                        switch (input.optString("method")) {
                            case "return": getDataFromAndroid(input.optString("data")); break;
                            case "config": onPdaConfigResult(input.optString("data")); break;
                            case "event": listenClientEvent(input.optString("event"), input.optString("data")); break;
                            default: break;
                        }
                    } catch (JSONException malformed) {
                        Log.w("AndroidBridge", "Invalid bridge message");
                    }
                });
    }

    public void resetPage() { txInjected = false; configureBridge(); }

    public void injectTx() {
        if (txInjected || webView == null) return;
        String js =
                "(function() {\n" +
                        "    if(window.__kanbanNative && window === window.top) {\n" +
                        "      var send = function(v){window.__kanbanNative.postMessage(JSON.stringify(v));};\n" +
                        "      window.Android = {getDataFromAndroid:function(data){send({method:'return',data:data});},\n" +
                        "        onPdaConfigResult:function(data){send({method:'config',data:data});},\n" +
                        "        listenClientEvent:function(event,data){send({method:'event',event:event,data:data});}};\n" +
                        "    }\n" +
                        "    if (window._tx) return;\n" +
                        "    var handlers = new Map();\n" +
                        "    window._tx = {\n" +
                        "        on: function(event, handler) {\n" +
                        "            if (!handlers.has(event)) handlers.set(event, []);\n" +
                        "            handlers.get(event).push(handler);\n" +
                        "        },\n" +
                        "        status: function(key, payload) {\n" +
                        "            console.log('[AndroidBridge] status', key, payload);\n" +
                        "        },\n" +
                        "        __emit: function(event, payload) {\n" +
                        "            var list = handlers.get(event);\n" +
                        "            if (list) {\n" +
                        "                list.forEach(function(fn) {\n" +
                        "                    try { fn(payload); } catch(e) { console.error(e); }\n" +
                        "                });\n" +
                        "            }\n" +
                        "        },\n" +
                        // 新增 __push 方法：前端调用推送事件给原生
                        "        __push: function(event, payload) {\n" +
                        "            if (window.Android && window.Android.listenClientEvent) {\n" +
                        "                var payloadStr = JSON.stringify(payload);\n" +
                        "                window.Android.listenClientEvent(event, payloadStr);\n" +
                        "            } else {\n" +
                        "                console.warn('[AndroidBridge] Native bridge not ready');\n" +
                        "            }\n" +
                        "        }\n" +
                        "    };\n" +
                        "})();";
        webView.evaluateJavascript(js, null);
        txInjected = true;
        Log.d("AndroidBridge", "_tx injected with __push");
    }

    /**
     * 原生向前端推送客户端事件（方式 A，推荐）
     * @param event 事件名称（例如 "meeting-started"）
     * @param data  事件载荷（可以是 JSON 对象、字符串等）
     */
    public void emitClientEvent(String event, Object data) throws JSONException {
        if (webView == null) return;
        String jsonData;
        if (data instanceof String) {
            jsonData = JSONObject.quote((String) data);
        } else {
            // 简单转换，实际可使用 Gson 等工具
            //jsonData = new JSONObject().put("data", data).toString();
            //jsonData = new Gson().toJson(data);
            jsonData = data.toString();
        }
        String js = BridgeScript.emit(event, jsonData);
        ((Activity) context).runOnUiThread(() -> {
            if (!UrlPolicy.sameOrigin(urlStorageManager.getSavedUrl(), webView.getUrl())) return;
            if (UrlPolicy.sameOrigin(urlStorageManager.getSavedUrl(), webView.getUrl())) {
                webView.evaluateJavascript(js, null);
            }
        });
    }

    // 供 JavaScript 调用的方法
    public void getDataFromAndroid(String data) {
        System.out.println("返回主页"+data);
        // 处理逻辑...
        if("return".equals(data)&&webView!=null){
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override
                public void run() {
                    if (context instanceof Activity) {
                        ((OnBackPressedListener) context).onReturnIndex();
                    }
                }
            });
        }

    }

    // 供原生代码调用的公共方法
    public void triggerGetData() {
        String result = "原生代码触发的数据";
        updateWebView(result);
    }

    // 更新 WebView 的通用方法
    void updateWebView(String data) {
        ((Activity) context).runOnUiThread(() -> {
            if (!UrlPolicy.sameOrigin(urlStorageManager.getSavedUrl(), webView.getUrl())) return;
            webView.evaluateJavascript(BridgeScript.call("updateInput", data), null);
        });
    }

    void returnWebView(String data) {
        ((Activity) context).runOnUiThread(() -> {
            if (!UrlPolicy.sameOrigin(urlStorageManager.getSavedUrl(), webView.getUrl())) return;
           webView.evaluateJavascript(BridgeScript.call("returnIndex", data), null);
        });
    }

    void notifyInform(String data) {
        ((Activity) context).runOnUiThread(() -> {
            if (!UrlPolicy.sameOrigin(urlStorageManager.getSavedUrl(), webView.getUrl())) return;
            // 检查数据长度
            if (data.length() > 1024 * 1024) { // 例如1MB限制
                sendLargeDataInChunks(data);
                return;
            }
            // 正常传输小数据
            String safeData = JSONObject.quote(data); // 正确转义JSON
            String jsCode = "notify(" + safeData + ")";
            webView.evaluateJavascript(jsCode, null);
           // webView.evaluateJavascript("javascript:notify('" + data + "')", null);
        });
    }

    private void sendLargeDataInChunks(String largeData) {
        final String page = webView.getUrl();
        int chunkSize = 1024 * 50; // 50KB每块
        for (int i = 0; i < largeData.length(); i += chunkSize) {
            int end = Math.min(i + chunkSize, largeData.length());
            String chunk = largeData.substring(i, end);

            final String jsCode = String.format(
                    "if (!window.__dataChunks) window.__dataChunks = [];" +
                            "window.__dataChunks.push(%s);" +
                            "if (window.__dataChunks.length === %d) {" + // 总块数
                            "  voicePlay(window.__dataChunks.join(''));" +
                            "  window.__dataChunks = null;" +
                            "}",
                    JSONObject.quote(chunk),
                    (int) Math.ceil((double) largeData.length() / chunkSize)
            );

            webView.postDelayed(() -> {
                if (!java.util.Objects.equals(page, webView.getUrl()) || !UrlPolicy.sameOrigin(urlStorageManager.getSavedUrl(), page)) return;
                webView.evaluateJavascript(jsCode, null);
            }, i / chunkSize * 100); // 添加小延迟避免阻塞
        }
    }

    /**
     * 通知前端不要开启mq
     * @param data
     */
    void notifyConfig(String data) {
        ((Activity) context).runOnUiThread(() -> {
            if (!UrlPolicy.sameOrigin(urlStorageManager.getSavedUrl(), webView.getUrl())) return;
            webView.evaluateJavascript(BridgeScript.call("notifyConfig", data), null);
        });
    }
    public void onPdaConfigResult(String result) {
        ((Activity) context).runOnUiThread(() -> {
            if (!UrlPolicy.sameOrigin(urlStorageManager.getSavedUrl(), webView.getUrl())) return;
            try {
                JSONObject jsonObject = new JSONObject(result);
                String audioInfo = "";
                if (jsonObject.has("audioInfo")) {
                    audioInfo = jsonObject.getString("audioInfo");
                    urlStorageManager.saveFrontEndChooseAudio(audioInfo);
                }

            } catch (JSONException e) {
                Log.w("AndroidBridge", "Invalid bridge configuration");
            }

        });
    }


    public void listenClientEvent(String event, String dataJson) {
        if (event == null || dataJson == null) return;

        System.out.println("调用了listenClientEvent方法");

        // 处理特定事件，例如 "auto-login"
        if ("auto-login".equals(event)) {
            try {
                JSONObject deviceInfo = new JSONObject();
                try {
                    deviceInfo.put("token",Constants.TOKEN);
                    deviceInfo.put(" username","maps");
                } catch (JSONException e) {
                    Log.w("AndroidBridge", "Invalid bridge configuration");
                }
                emitClientEvent("auto-login",deviceInfo);


            } catch (JSONException e) {
                e.printStackTrace();
            }
        }


    }
}
