package com.cloume.maps.broadcast;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.cloume.maps.common.Constants;
import com.cloume.maps.service.BootUpService;
import com.cloume.maps.view.WebViewLoader;

public class ReceiverScanCodeBroadcast extends BroadcastReceiver {

    private WebViewLoader webViewLoader;
    public ReceiverScanCodeBroadcast(WebViewLoader view){
        this.webViewLoader = view;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        Log.i("MyBootReceiver", "onReceive action=" + intent.getAction());
        // 处理接收到的广播
        String action = intent.getAction();
        if (action != null) {
            if (action.equals(Intent.ACTION_BATTERY_LOW)) {
                System.out.println("电量低广播");
            } else if (action.equals(Constants.Broadcast.SCAN_CODE_BROADCAST)) {
                String data = intent.getStringExtra("data");
//                webViewLoader.triggerAndroidBridge(data);
                System.out.println(data);
            }
            //接受开发完成广播
            if(Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())){
                Log.d("BootReceiver", "手机开机完成，开始启动服务...");
                // 启动一个用于解锁屏幕和唤醒应用的服务
                Intent serviceIntent = new Intent(context, BootUpService.class);
                // Android 8.0 (API 26) 及以上版本需要用 startForegroundService()
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent);
                } else {
                    context.startService(serviceIntent);
                }
            }
        }
    }
    public ReceiverScanCodeBroadcast() {
        // 可以留空，也可以加一些调试日志
    }
}
