package com.cloume.maps.view;

import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

@RunWith(AndroidJUnit4.class)
public class BridgeIsolationTest {
    @Test public void onlyTrustedMainFrameCanSendAcceptedMessages() throws Exception {
        assumeTrue(WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER));
        List<String> accepted = new CopyOnWriteArrayList<>();
        List<String> rejected = new CopyOnWriteArrayList<>();
        CountDownLatch done = new CountDownLatch(3);
        WebView[] holder = new WebView[1];
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            WebView view = new WebView(InstrumentationRegistry.getInstrumentation().getTargetContext());
            holder[0] = view;
            view.getSettings().setJavaScriptEnabled(true);
            WebViewCompat.addWebMessageListener(view, "bridge", Collections.singleton("https://board.test"),
                    (webView, message, origin, main, reply) -> {
                        if (UrlPolicy.acceptsBridge("https://board.test", webView.getUrl(), origin.toString(), main)) {
                            accepted.add(message.getData());
                        } else rejected.add(message.getData());
                        done.countDown();
                    });
            view.setWebViewClient(new WebViewClient() {
                @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
                    String url = request.getUrl().toString();
                    String html;
                    if (url.endsWith("/main")) {
                        html = "<script>bridge.postMessage('main');window.addEventListener('message',e=>{if(e.origin==='https://foreign.test')bridge.postMessage('foreign-type:'+e.data);});</script>"
                                + "<iframe src='https://board.test/child'></iframe><iframe src='https://foreign.test/child'></iframe>";
                    } else if (url.startsWith("https://board.test")) {
                        html = "<script>bridge.postMessage('same-origin-child');</script>";
                    } else {
                        html = "<script>parent.postMessage(typeof bridge,'https://board.test');</script>";
                    }
                    return new WebResourceResponse("text/html", "UTF-8", new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)));
                }
            });
            view.loadUrl("https://board.test/main");
        });
        try {
            assertTrue("WebView frame callbacks timed out", done.await(15, TimeUnit.SECONDS));
            assertTrue(accepted.contains("main"));
            assertTrue(accepted.contains("foreign-type:undefined"));
            assertFalse(accepted.contains("same-origin-child"));
            assertTrue(rejected.contains("same-origin-child"));
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> holder[0].destroy());
        }
    }
}
