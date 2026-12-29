package com.cloume.maps.view;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebViewRenderProcess;
import android.webkit.WebViewRenderProcessClient;

import com.cloume.maps.R;
import com.cloume.maps.BuildConfig;
import com.cloume.maps.common.Constants;
import com.cloume.maps.repository.UrlStorageManager;
import com.cloume.maps.service.OnJsCallbackListener;
import com.cloume.maps.utils.DeviceUtil;
import com.cloume.maps.utils.MD5Util;

import org.json.JSONException;
import org.json.JSONObject;

public class WebViewLoader implements WebViewActionCallback{
    private Activity activity;
    private WebView webView;
    private View loadingLayout, errorLayout;

    private UrlStorageManager urlStorageManager;

    private boolean isError = false;
    private AndroidBridge androidBridge;
    public WebViewLoader(Activity activity) {
        if (activity == null) {
            throw new IllegalArgumentException("Activity cannot be null!");
        }
        this.activity = activity;

        // 初始化视图
        loadingLayout = activity.findViewById(R.id.layout_loading);
        errorLayout = activity.findViewById(R.id.layout_error);
        webView = activity.findViewById(R.id.webView);
        //清除缓存数据
        webView.clearCache(true);

        // 在WebView设置中启用这些选项（挂后台）
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setDatabaseEnabled(true);
        webView.getSettings().setCacheMode(WebSettings.LOAD_DEFAULT);

        webView.getSettings().setAllowContentAccess(true);
        webView.getSettings().setAllowFileAccess(true);
        webView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);
        // 重要设置
        webView.getSettings().setMediaPlaybackRequiresUserGesture(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            webView.getSettings().setMediaPlaybackRequiresUserGesture(false);
        }
        // 设置WebChromeClient
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest request) {
                request.deny();
            }
        });

            // 关键：允许后台执行JavaScript
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                webView.setWebViewRenderProcessClient(new WebViewRenderProcessClient() {
                    @Override
                    public void onRenderProcessResponsive(WebView view, WebViewRenderProcess renderer) {}

                    @Override
                    public void onRenderProcessUnresponsive(WebView view, WebViewRenderProcess renderer) {}
                });
            }


        // 检查关键视图是否初始化成功
        if (loadingLayout == null) {
            Log.e("WebViewLoader", "loadingLayout not found in layout!");
        }
        if (errorLayout == null) {
            Log.e("WebViewLoader", "errorLayout not found in layout!");
        }
        if (webView == null) {
            Log.e("WebViewLoader", "WebView not found in layout!");
            return; // 终止初始化
        }

        setupWebView();

    }
    public void showLoading() {
        if (loadingLayout != null) {
            loadingLayout.setVisibility(View.VISIBLE);
            // 强制刷新 UI
            loadingLayout.post(() -> {
                loadingLayout.invalidate();
                loadingLayout.requestLayout();
            });
        }
        if (errorLayout != null) {
            errorLayout.setVisibility(View.GONE);
        }
        if (webView != null) {
            webView.setVisibility(View.GONE);
        }
    }

    private void showWebContent() {
        if (loadingLayout != null) loadingLayout.setVisibility(View.GONE);
        if (errorLayout != null) errorLayout.setVisibility(View.GONE);
        if (webView != null) webView.setVisibility(View.VISIBLE);
    }

    public void showError() {
        if (loadingLayout != null) {
            loadingLayout.setVisibility(View.GONE);
        }
        if (errorLayout != null) {
            errorLayout.setVisibility(View.VISIBLE);
        }
        if (webView != null) {
            webView.setVisibility(View.GONE);
        }
    }
    public void setupWebView() {
        webView.setWebViewClient(new CustomWebViewClient());
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        // 注入 Java 对象到 JavaScript 环境（命名约定：避免使用 $ 或 _）
        if (androidBridge == null) {
            androidBridge = new AndroidBridge(activity, webView);
            webView.addJavascriptInterface(androidBridge, "AndroidBridge");
        }
        urlStorageManager = new UrlStorageManager(activity);
        if(urlStorageManager.getPassword() == null){
            urlStorageManager.savePassword(MD5Util.getMd5(Constants.password.VERIFY_PASSWORD));
        }
        // 使用 Handler 延迟加载网页，确保主线程畅通
        showLoading();
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            String url = urlStorageManager.getSavedUrl();
            if (UrlPolicy.origin(url) == null) {
                showError();
                return;
            }
            webView.loadUrl(url);
        }, 2000); // 适当延迟


    }

    public WebView getWebView() {
        return webView;
    }

    public void destroyWebView() {
        if (webView != null) {
            webView.destroy();
        }
    }

    @Override
    public void triggerAndroidBridge(String data) {
        activity.runOnUiThread(() -> {
            androidBridge.updateWebView(data); // 更新 WebView
        });
    }

    /**
     * 返回键
     * @param data
     */
    @Override
    public void returnIndexView(String data) {
        activity.runOnUiThread(()->{
            androidBridge.returnWebView(data);
        });
    }

    public class CustomWebViewClient extends WebViewClient {
        private boolean errorOccurred = false;

        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            super.onPageStarted(view, url, favicon);
            errorOccurred = false;
            if (androidBridge != null) androidBridge.resetPage();
            showLoading();
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            System.out.println("url"+url);
            if (!errorOccurred && url.equals(view.getUrl())) {
                // 加载成功逻辑
                showWebContent();
                if (!UrlPolicy.sameOrigin(urlStorageManager.getSavedUrl(), url)) return;
                // 注入 _tx 对象（新增）
                if (androidBridge != null) {
                    androidBridge.injectTx();
                }
                //给前端推送消息
                notifyConfig(Constants.MESSAGE.NOTIFY_CONFIG);
                JSONObject deviceInfo = new JSONObject();
                JSONObject systemInfo = new JSONObject();
                try {
                    systemInfo.put("mac",DeviceUtil.getMacAddress());
                    systemInfo.put("ip",DeviceUtil.getIP());

                    deviceInfo.put("token",Constants.TOKEN);
                    deviceInfo.put(" username","maps");
                    deviceInfo.put("userId","2");
                    deviceInfo.put("systemInfo",systemInfo);

                } catch (JSONException e) {
                    throw new RuntimeException(e);
                }
                emitClientEvent("auto-login",deviceInfo);

            }
            super.onPageFinished(view, url);
        }

        public void onReceivedError(
                WebView view,
                WebResourceRequest request,
                WebResourceError error
        ) {
            if (request.isForMainFrame()) {
                handleError(view);
            }
        }

        @Override
        public void onReceivedError(
                WebView view,
                int errorCode,
                String description,
                String failingUrl
        ) {
            handleError(view);
        }

        private void handleError(WebView view) {
            errorOccurred = true;
            showError();
        }
    }

    @Override
    public void notifyInform(String data) {
        activity.runOnUiThread(()->{
            androidBridge.notifyInform(data);
        });
    }

    @Override
    public void notifyConfig(String data) {
        activity.runOnUiThread(()->{
            androidBridge.notifyConfig(data);
        });
    }


    @Override
    public void emitClientEvent(String event, Object data) {
        activity.runOnUiThread(()->{
            try {
                androidBridge.emitClientEvent(event,data);
            } catch (JSONException e) {
                throw new RuntimeException(e);
            }
        });
    }


}


