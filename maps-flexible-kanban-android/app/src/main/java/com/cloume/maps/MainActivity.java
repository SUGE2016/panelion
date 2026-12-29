package com.cloume.maps;

import androidx.appcompat.app.AppCompatActivity;

import android.accessibilityservice.AccessibilityService;
import android.app.AlertDialog;
import android.app.Application;
import android.app.TaskStackBuilder;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.RemoteException;
import android.os.StrictMode;
import android.os.SystemClock;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.text.TextUtils;
import android.util.Log;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.WindowManager;
import android.widget.Toast;

import com.cloume.maps.broadcast.ReceiverScanCodeBroadcast;
import com.cloume.maps.common.Constants;
import com.cloume.maps.event.HttpCallBack;
import com.cloume.maps.repository.UrlStorageManager;
import com.cloume.maps.service.MQConnectionCallback;
import com.cloume.maps.service.MQKeepAliveService;
import com.cloume.maps.service.VoicePlayService;
import com.cloume.maps.utils.DeviceUtil;
import com.cloume.maps.utils.HttpUtil;
import com.cloume.maps.utils.RabbitMQUtil;
import com.cloume.maps.view.OnBackPressedListener;
import com.cloume.maps.view.WebViewLoader;
import com.sunmi.rfid.RFIDHelper;
import com.sunmi.rfid.RFIDManager;
import com.sunmi.rfid.ReaderCall;
import com.sunmi.rfid.constant.CMD;
import com.sunmi.rfid.constant.ParamCts;
import com.sunmi.rfid.entity.DataParameter;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.reactivex.Observable;
import io.reactivex.ObservableOnSubscribe;
import io.reactivex.Observer;
import io.reactivex.disposables.Disposable;

public class MainActivity extends AppCompatActivity  implements OnBackPressedListener, MQConnectionCallback {
    private static final int KEYCODE_UHF = 288;
    private static final int RFID_MODEL_NONE = 100;
    //登录页面
    private WebViewLoader webViewLoader;
    //接收广播
    private ReceiverScanCodeBroadcast receiver;
    private BroadcastReceiver mqMessageReceiver;

    private VoicePlayService voicePlayService;

    public TextToSpeech tts;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private PowerManager powerManager;

    private UrlStorageManager urlStorageManager;
    private boolean rfidReading = false;
    private boolean rfidInventoryRunning = false;
    private boolean rfidCallbackRegistered = false;
    private int rfidReadCount = 0;

    private final ReaderCall rfidReaderCall = new ReaderCall() {
        @Override
        public void onSuccess(byte cmd, DataParameter params) throws RemoteException {
            if (cmd == CMD.REAL_TIME_INVENTORY || cmd == CMD.CUSTOMIZED_SESSION_TARGET_INVENTORY) {
                rfidInventoryRunning = false;
                if (rfidReading) {
                    startRFIDInventoryOnce();
                }
            }
        }

        @Override
        public void onTag(byte cmd, byte state, DataParameter tag) throws RemoteException {
            if (tag == null) {
                return;
            }
            if (cmd == CMD.REAL_TIME_INVENTORY || cmd == CMD.CUSTOMIZED_SESSION_TARGET_INVENTORY) {
                sendRFIDTagToJs(tag);
            }
        }

        @Override
        public void onFailed(byte cmd, byte errorCode, String msg) throws RemoteException {
            if (cmd == CMD.REAL_TIME_INVENTORY || cmd == CMD.CUSTOMIZED_SESSION_TARGET_INVENTORY) {
                rfidInventoryRunning = false;
                Log.w("RFID", "inventory failed: " + msg + "(" + String.format(Locale.US, "%02X", errorCode) + ")");
                if (rfidReading) {
                    startRFIDInventoryOnce();
                }
            }
        }
    };


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        //主页
        setContentView(R.layout.webjoin);
        // 在 Activity 显示时点亮并解锁屏幕
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        //自启动
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        //打开网页
        webViewLoader = new WebViewLoader(this);
        //导航栏
        //Toolbar myToolbar = findViewById(R.id.my_toolbar);
        //setSupportActionBar(myToolbar);
        //动态注册广播
        broadcastStart();
        // 隐藏标题栏（支持 AppCompatActivity）
        if (getSupportActionBar() != null) {
            //getSupportActionBar().hide(); // 完全隐藏 ActionBar
        }
        // 网页加载失败重试按钮点击事件
        findViewById(R.id.btn_retry).setOnClickListener(v -> {
            webViewLoader.setupWebView();
        });
        //异常页面设置加载页面
        findViewById(R.id.btn_setting).setOnClickListener(v -> {
            Intent intent = new Intent(this, PasswordVerifyActivity.class);
            startActivity(intent);
        });
        //加载页面设置
        findViewById(R.id.load_setting).setOnClickListener(v -> {
            Intent intent = new Intent(this, PasswordVerifyActivity.class);
            startActivity(intent);
        });
        //查看详细日志；可以随便删除
       /* StrictMode.setThreadPolicy(new StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .penaltyLog()
                .build());*/
        // 注册接收MQ消息的广播接收器
        // 注册MQ消息接收器
        registerMQMessageReceiver();

        // 设置MQ连接回调
        MQKeepAliveService.setConnectionCallback(this);

        // 启动服务
        startMQKeepAliveService();
        powerManager = (PowerManager) getSystemService(POWER_SERVICE);

        //初始化音频
        voicePlayService = new VoicePlayService(this);

        //初始化保存服务
        urlStorageManager = new UrlStorageManager(this);

        //注册设备
        registerDevice();

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

    }

    @Override
    protected void onDestroy() {
        stopRFIDInventory();
        if (webViewLoader != null) {
            webViewLoader.destroyWebView();
        }
        if (receiver != null) {
            // 务必取消注册，避免内存泄漏
            unregisterReceiver(receiver);
        }
        // 取消注册消息接收器
        if (mqMessageReceiver != null) {
            unregisterReceiver(mqMessageReceiver);
        }
        // 取消回调
        MQKeepAliveService.setConnectionCallback(null);
        super.onDestroy();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event != null && event.getKeyCode() == KEYCODE_UHF) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) {
                    Log.i("RFID", "physical key down");
                    startRFIDInventory();
                }
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_UP) {
                Log.i("RFID", "physical key up");
                stopRFIDInventory();
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onBackPressed() {
        if (webViewLoader != null) {
            webViewLoader.returnIndexView("返回上层页面");
        }
    }


    /**
     * 监听广播
     */
    public void broadcastStart() {
        // 创建 IntentFilter 并添加要监听的 Action
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_BATTERY_LOW);
        filter.addAction(Constants.Broadcast.SCAN_CODE_BROADCAST);//扫码广播
        // 实例化 BroadcastReceiver 并注册
        receiver = new ReceiverScanCodeBroadcast(webViewLoader);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, RECEIVER_EXPORTED);
        } else {
            registerReceiver(receiver, filter);
        }
    }

    /**
     * 发送广播
     */
    public void sendScanCodeBroadcast(String broadcast) {
        Intent intent = new Intent(broadcast);
        intent.putExtra("data", "source_byte");
        sendBroadcast(intent);
    }

    @Override
    public void onReturnIndex() {
        super.onBackPressed();
    }


    /**
     * 加载导航栏
     *
     * @param menu The options menu in which you place your items.
     * @return
     */
    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.main_menu, menu);
        return true;
    }

    /**
     * 导航栏被点击事件
     *
     * @param item The menu item that was selected.
     * @return
     */
    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_settings) {
            Intent intent = new Intent(this, PasswordVerifyActivity.class);
            startActivity(intent);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
    // 注册网络状态监听
    @Override
    public void onConnectionSuccess() {
        runOnUiThread(() -> {
            Toast.makeText(this, "MQ连接成功", Toast.LENGTH_SHORT).show();
            // 更新UI
            //listenQueue();
        });
    }

    @Override
    public void onConnectionFailure(String error) {
        runOnUiThread(() -> {
            Toast.makeText(this, "MQ连接失败: " + error, Toast.LENGTH_SHORT).show();
        });
    }

    private void startMQKeepAliveService() {
        Intent serviceIntent = new Intent(this, MQKeepAliveService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent);
        } else {
            startService(serviceIntent);
        }
    }

    private void registerMQMessageReceiver() {
        mqMessageReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if ("MQ_NEW_MESSAGE".equals(intent.getAction())) {
                    handleScreenState();

                    String message = intent.getStringExtra("message");
                    if (message == null || message.isEmpty()) {
                        Log.w("MQReceiver", "Received null or empty message");
                        return;
                    }

                    Log.d("MQReceiver", "Raw message: " + message);

                    try {
                        JSONObject jsonObject = new JSONObject(message);

                        // ✅ 1. 获取 type
                        String type = null;
                        if (jsonObject.has("type")) {
                            type = jsonObject.getString("type");
                        } else {
                            Log.w("MQReceiver", "Missing 'type' field");
                            return;
                        }

                        // ✅ 2. 获取 message 对象
                        JSONObject mqMessage = null;
                        if (jsonObject.has("message")) {
                            mqMessage = jsonObject.getJSONObject("message");
                        } else {
                            Log.w("MQReceiver", "Missing 'message' field in root");
                            return;
                        }

                        // ✅ 3. 获取 messageType
                        String messageType = null;
                        if (mqMessage.has("messageType")) {
                            // 注意：messageType 是 int 类型（值为 4），不是字符串
                            int typeInt = mqMessage.getInt("messageType");
                            messageType = String.valueOf(typeInt); // 转成字符串比较，或直接比数字
                        }

                        // ✅ 4. 获取 data 字符串（注意：data 是字符串，不是 JSON 对象！）
                        String dataStr = null;
                        if (mqMessage.has("data")) {
                            dataStr = mqMessage.getString("data"); // ✅ 获取字符串
                        } else {
                            Log.w("MQReceiver", "Missing 'data' in message");
                            return;
                        }

                        // ✅ 5. 解析 data 字符串为 JSON
                        JSONObject dataJson = new JSONObject(dataStr); // ✅ 解析字符串

                        // ✅ 6. 获取 messageData
                        JSONObject messageData = null;
                        if (dataJson.has("messageData")) {
                            messageData = dataJson.getJSONObject("messageData");
                        } else {
                            Log.w("MQReceiver", "Missing 'messageData' in data");
                            return;
                        }

                        // ✅ 7. 获取 scene
                        String scene = null;
                        if (messageData.has("message")) {
                            scene = messageData.getString("message");
                        } else {
                            Log.w("MQReceiver", "Missing 'message' in messageData");
                            // 可选 return;
                        }
                        System.out.println(urlStorageManager.getAudioPlayScene());
                        // ✅ 8. 业务逻辑判断
                        // 注意：Constants.MESSAGE.MESSAGE_TYPE 可能是字符串 "4"，而 messageType 是 "4"
                        if (Constants.MESSAGE.TYPE.equals(type) &&
                                Constants.MESSAGE.MESSAGE_TYPE.equals(messageType) &&
                                urlStorageManager.getVoicePlaySwitchStatus() &&
                                urlStorageManager.getAudioPlayScene() != null &&
                                urlStorageManager.getAudioPlayScene().equals(scene)) {
                            if (voicePlayService != null) {
                                voicePlayService.playAudio();
                            }
                        } else if(!Constants.MESSAGE.TYPE.equals(type) &&
                                !Constants.MESSAGE.MESSAGE_TYPE.equals(messageType) ){
                            if (webViewLoader != null) {
                                webViewLoader.notifyInform(message);
                            }
                        }

                    } catch (JSONException e) {
                        Log.e("MQReceiver", "JSON 解析失败", e);
                        Log.e("MQReceiver", "出错的原始数据: " + message);
                        webViewLoader.notifyInform(message);
                    }
                }
            }
        };


        IntentFilter filter = new IntentFilter("MQ_NEW_MESSAGE");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(mqMessageReceiver, filter, RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(mqMessageReceiver, filter);
        }
    }

    private void handleScreenState() {
        if (powerManager != null && !powerManager.isInteractive()) {
            // 屏幕关闭时保持WebView活跃
            webViewLoader.getWebView().onResume();
            webViewLoader.getWebView().resumeTimers();
        }
    }
    private void startRFIDInventory() {
        RFIDHelper helper = safeGetRFIDHelper();
        if (!isRFIDReady(helper)) {
            RFIDManager.getInstance().connect(getApplicationContext());
            Toast.makeText(this, "RFID服务未就绪", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            rfidReading = true;
            if (!rfidCallbackRegistered) {
                helper.registerReaderCall(rfidReaderCall);
                rfidCallbackRegistered = true;
            }
            startRFIDInventoryOnce();
        } catch (Exception e) {
            rfidReading = false;
            rfidCallbackRegistered = false;
            Log.e("RFID", "start inventory failed", e);
            Toast.makeText(this, "启动RFID读取失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void stopRFIDInventory() {
        rfidReading = false;
        RFIDHelper helper = safeGetRFIDHelper();
        if (helper != null) {
            try {
                if (rfidInventoryRunning) {
                    helper.inventory((byte) 1);
                }
                if (rfidCallbackRegistered) {
                    helper.unregisterReaderCall();
                }
            } catch (Exception e) {
                Log.w("RFID", "stop inventory failed", e);
            }
        }
        rfidInventoryRunning = false;
        rfidCallbackRegistered = false;
    }

    private void startRFIDInventoryOnce() {
        RFIDHelper helper = safeGetRFIDHelper();
        if (!rfidReading || rfidInventoryRunning || !isRFIDReady(helper)) {
            return;
        }
        try {
            int model = helper.getScanModel();
            rfidInventoryRunning = true;
            helper.customizedSessionTargetInventory(
                    (byte) 0x01,
                    (byte) 0x00,
                    (byte) 0x00,
                    (byte) 0x00,
                    (byte) 0x00,
                    getRFIDRepeat(model)
            );
        } catch (Exception e) {
            rfidInventoryRunning = false;
            Log.e("RFID", "start inventory once failed", e);
        }
    }

    private RFIDHelper safeGetRFIDHelper() {
        try {
            return RFIDManager.getInstance().getHelper();
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isRFIDReady(RFIDHelper helper) {
        if (helper == null) {
            return false;
        }
        try {
            return helper.getScanModel() != RFID_MODEL_NONE;
        } catch (Exception e) {
            return false;
        }
    }

    private byte getRFIDRepeat(int model) {
        return (byte) 1;
    }

    private void sendRFIDTagToJs(DataParameter tag) {
        String epc = tag.getString(ParamCts.TAG_EPC);
        if (TextUtils.isEmpty(epc) || webViewLoader == null) {
            return;
        }
        rfidReadCount++;
        Log.i("RFID", "read EPC: " + epc);
        webViewLoader.triggerAndroidBridge(epc);
    }

    private String formatRFIDRssi(String rawRssi) {
        try {
            return String.valueOf(Integer.parseInt(rawRssi) - 129);
        } catch (Exception e) {
            return rawRssi == null ? "" : rawRssi;
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopRFIDInventory();
        // 确保在Activity停止时释放MediaPlayer资源
        voicePlayService.releaseMediaPlayer();
    }
    /**
     * 设备注册
     */
    public void registerDevice() {
        Observable.create((ObservableOnSubscribe<String>) emitter -> {
                HttpUtil.registerDevice(new HttpCallBack() {
                    @Override
                    public void onFailure(int code, String message) {
                        System.out.println(code);
                    }

                    @Override
                    public void onResponse(String result) {
                        System.out.println(result);
                    }

                });

        }).subscribe(new Observer<String>() {
            @Override
            public void onSubscribe(Disposable d) {

            }

            @Override
            public void onNext(String s) {

            }

            @Override
            public void onError(Throwable e) {

            }

            @Override
            public void onComplete() {

            }
        });
    }

}
