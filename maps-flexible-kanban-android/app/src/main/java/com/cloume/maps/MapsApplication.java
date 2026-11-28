package com.cloume.maps;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.sunmi.rfid.RFIDHelper;
import com.sunmi.rfid.RFIDManager;

public class MapsApplication extends Application {
    private static final String TAG = "MapsApplication";
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    public void onCreate() {
        super.onCreate();
        initRFID();
    }

    @Override
    public void onTerminate() {
        try {
            RFIDManager.getInstance().disconnect();
        } catch (Exception e) {
            Log.w(TAG, "disconnect RFID failed", e);
        }
        super.onTerminate();
    }

    private void initRFID() {
        try {
            Log.i(TAG, "RFID init start");
            RFIDManager.getInstance().setPrintLog(true);
            RFIDManager.getInstance().connect(this);
            Log.i(TAG, "RFID connect called");
            handler.postDelayed(this::checkRFIDReady, 1000);
            handler.postDelayed(this::checkRFIDReady, 3000);
        } catch (Exception e) {
            Log.w(TAG, "connect RFID failed", e);
        }
    }

    private void checkRFIDReady() {
        try {
            RFIDHelper helper = RFIDManager.getInstance().getHelper();
            int model = helper.getScanModel();
            Log.i(TAG, "RFID helper ready, model: " + model);
        } catch (Exception e) {
            Log.w(TAG, "RFID helper not ready yet: " + e.getMessage());
        }
    }
}
