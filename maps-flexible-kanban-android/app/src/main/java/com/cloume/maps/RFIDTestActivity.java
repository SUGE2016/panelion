package com.cloume.maps;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.view.KeyEvent;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.sunmi.rfid.RFIDHelper;
import com.sunmi.rfid.RFIDManager;
import com.sunmi.rfid.ReaderCall;
import com.sunmi.rfid.constant.CMD;
import com.sunmi.rfid.constant.ParamCts;
import com.sunmi.rfid.entity.DataParameter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class RFIDTestActivity extends AppCompatActivity {
    private static final int MODEL_NONE = 100;
    private static final int KEYCODE_UHF = 288;
    private static final int CONNECT_CHECK_DELAY_MS = 500;
    private static final int CONNECT_CHECK_MAX_COUNT = 20;

    private TextView statusText;
    private TextView resultText;
    private Button inventoryButton;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean reading = false;
    private boolean inventoryRunning = false;
    private boolean callbackRegistered = false;
    private int connectCheckCount = 0;
    private int totalReadCount = 0;
    private final Map<String, TagInfo> tagMap = new LinkedHashMap<>();

    private final Runnable checkConnectRunnable = new Runnable() {
        @Override
        public void run() {
            checkRFIDConnected();
        }
    };

    private final ReaderCall readerCall = new ReaderCall() {
        @Override
        public void onSuccess(byte cmd, DataParameter params) throws RemoteException {
            if (cmd == CMD.REAL_TIME_INVENTORY || cmd == CMD.CUSTOMIZED_SESSION_TARGET_INVENTORY) {
                inventoryRunning = false;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        updateStatus();
                    }
                });
                if (reading) {
                    startInventoryOnce();
                }
            }
        }

        @Override
        public void onTag(byte cmd, byte state, DataParameter tag) throws RemoteException {
            if (tag == null) {
                return;
            }
            if (cmd == CMD.REAL_TIME_INVENTORY || cmd == CMD.CUSTOMIZED_SESSION_TARGET_INVENTORY) {
                handleInventoryTag(tag);
            }
        }

        @Override
        public void onFailed(byte cmd, byte errorCode, String msg) throws RemoteException {
            if (cmd == CMD.REAL_TIME_INVENTORY || cmd == CMD.CUSTOMIZED_SESSION_TARGET_INVENTORY) {
                inventoryRunning = false;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        statusText.setText("读取失败: " + msg + "(" + String.format(Locale.US, "%02X", errorCode) + ")");
                    }
                });
                if (reading) {
                    startInventoryOnce();
                }
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_rfid_test);

        statusText = findViewById(R.id.rfid_status_text);
        resultText = findViewById(R.id.rfid_result_text);
        inventoryButton = findViewById(R.id.rfid_inventory_button);
        Button clearButton = findViewById(R.id.rfid_clear_button);
        Button backButton = findViewById(R.id.rfid_back_button);

        inventoryButton.setText("按住实体RFID键读取");
        inventoryButton.setOnClickListener(view ->
                Toast.makeText(this, "请按设备实体RFID键读取", Toast.LENGTH_SHORT).show());
        clearButton.setOnClickListener(view -> {
            tagMap.clear();
            totalReadCount = 0;
            renderTags();
            updateStatus();
        });
        backButton.setOnClickListener(view -> finish());

        connectRFID();
    }

    @Override
    protected void onPause() {
        stopInventory();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(checkConnectRunnable);
        stopInventory();
        super.onDestroy();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KEYCODE_UHF) {
            if (event == null || event.getRepeatCount() == 0) {
                startInventory();
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KEYCODE_UHF) {
            stopInventory();
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    private void connectRFID() {
        try {
            statusText.setText("RFID服务连接中...");
            RFIDManager.getInstance().setPrintLog(true);
            RFIDManager.getInstance().connect(getApplicationContext());
            connectCheckCount = 0;
            handler.postDelayed(checkConnectRunnable, CONNECT_CHECK_DELAY_MS);
        } catch (Exception e) {
            statusText.setText("RFID服务连接失败: " + e.getMessage());
        }
    }

    private void checkRFIDConnected() {
        RFIDHelper helper = safeGetHelper();
        if (helper != null) {
            try {
                int model = helper.getScanModel();
                if (model == MODEL_NONE) {
                    statusText.setText("未检测到RFID模块");
                    return;
                }
                statusText.setText("RFID服务已连接，按住实体RFID键读取，型号: " + model);
                return;
            } catch (Exception e) {
                statusText.setText("读取RFID型号失败: " + e.getMessage());
                return;
            }
        }

        connectCheckCount++;
        if (connectCheckCount < CONNECT_CHECK_MAX_COUNT) {
            statusText.setText("RFID服务连接中...(" + connectCheckCount + ")");
            handler.postDelayed(checkConnectRunnable, CONNECT_CHECK_DELAY_MS);
        } else {
            statusText.setText("RFID服务暂未就绪，请确认设备支持RFID后重试");
        }
    }

    private void startInventory() {
        RFIDHelper helper = safeGetHelper();
        if (!checkRFIDReady(helper)) {
            connectRFID();
            return;
        }
        try {
            reading = true;
            inventoryButton.setText("正在读取，松开实体键停止");
            if (!callbackRegistered) {
                helper.registerReaderCall(readerCall);
                callbackRegistered = true;
            }
            startInventoryOnce();
            updateStatus();
        } catch (Exception e) {
            reading = false;
            callbackRegistered = false;
            inventoryButton.setText("按住实体RFID键读取");
            statusText.setText("启动读取失败: " + e.getMessage());
        }
    }

    private void stopInventory() {
        reading = false;
        inventoryButton.setText("按住实体RFID键读取");
        RFIDHelper helper = safeGetHelper();
        if (helper != null) {
            try {
                if (inventoryRunning) {
                    helper.inventory((byte) 1);
                }
                if (callbackRegistered) {
                    helper.unregisterReaderCall();
                }
            } catch (Exception ignored) {
            }
        }
        callbackRegistered = false;
        inventoryRunning = false;
        updateStatus();
    }

    private void startInventoryOnce() {
        RFIDHelper helper = safeGetHelper();
        if (!reading || inventoryRunning || !checkRFIDReady(helper)) {
            return;
        }
        try {
            int model = helper.getScanModel();
            inventoryRunning = true;
            helper.customizedSessionTargetInventory(
                    (byte) 0x01,
                    (byte) 0x00,
                    (byte) 0x00,
                    (byte) 0x00,
                    (byte) 0x00,
                    getRepeat(model)
            );
        } catch (Exception e) {
            inventoryRunning = false;
            statusText.setText("启动读取失败: " + e.getMessage());
        }
    }

    private RFIDHelper safeGetHelper() {
        try {
            return RFIDManager.getInstance().getHelper();
        } catch (RuntimeException e) {
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private boolean checkRFIDReady(RFIDHelper helper) {
        if (helper == null) {
            Toast.makeText(this, "RFID服务未就绪", Toast.LENGTH_SHORT).show();
            statusText.setText("RFID服务未就绪，请稍后重试");
            return false;
        }
        try {
            int model = helper.getScanModel();
            if (model == MODEL_NONE) {
                Toast.makeText(this, "未检测到RFID模块", Toast.LENGTH_SHORT).show();
                statusText.setText("未检测到RFID模块");
                return false;
            }
        } catch (RemoteException e) {
            Toast.makeText(this, "读取RFID型号失败", Toast.LENGTH_SHORT).show();
            statusText.setText("读取RFID型号失败: " + e.getMessage());
            return false;
        }
        return true;
    }

    private byte getRepeat(int model) {
        return (byte) 1;
    }

    private void handleInventoryTag(DataParameter tag) {
        String epc = tag.getString(ParamCts.TAG_EPC);
        if (epc == null || epc.trim().isEmpty()) {
            return;
        }
        String pc = tag.getString(ParamCts.TAG_PC);
        String freq = tag.getString(ParamCts.TAG_FREQ);
        String rssi = formatRssi(tag.getString(ParamCts.TAG_RSSI, "129"));
        totalReadCount++;

        TagInfo info = tagMap.get(epc);
        if (info == null) {
            info = new TagInfo(epc, pc, rssi, freq);
            tagMap.put(epc, info);
        } else {
            info.pc = pc;
            info.rssi = rssi;
            info.freq = freq;
        }
        info.count++;

        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                renderTags();
                updateStatus();
            }
        });
    }

    private String formatRssi(String rawRssi) {
        try {
            return String.valueOf(Integer.parseInt(rawRssi) - 129);
        } catch (Exception e) {
            return rawRssi == null ? "" : rawRssi;
        }
    }

    private void updateStatus() {
        String state = reading ? "读取中" : "已停止";
        statusText.setText(state + "，标签数: " + tagMap.size() + "，总读取: " + totalReadCount);
    }

    private void renderTags() {
        if (tagMap.isEmpty()) {
            resultText.setText("");
            return;
        }
        List<TagInfo> tags = new ArrayList<>(tagMap.values());
        StringBuilder builder = new StringBuilder();
        for (int i = tags.size() - 1; i >= 0; i--) {
            TagInfo tag = tags.get(i);
            builder.append("EPC: ").append(tag.epc).append('\n')
                    .append("PC: ").append(nullToEmpty(tag.pc))
                    .append("  RSSI: ").append(nullToEmpty(tag.rssi))
                    .append("  FREQ: ").append(nullToEmpty(tag.freq))
                    .append("  次数: ").append(tag.count)
                    .append("\n\n");
        }
        resultText.setText(builder.toString().trim());
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static class TagInfo {
        final String epc;
        String pc;
        String rssi;
        String freq;
        int count;

        TagInfo(String epc, String pc, String rssi, String freq) {
            this.epc = epc;
            this.pc = pc;
            this.rssi = rssi;
            this.freq = freq;
        }
    }
}
