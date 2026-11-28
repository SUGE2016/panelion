package com.cloume.maps.service;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.cloume.maps.MainActivity;

public class BootUpService extends Service {
    private static final int NOTIFICATION_ID = 1001;
    private static final int REQUEST_OVERLAY_PERMISSION = 1002;

    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel("boot_channel",
                    "开机启动服务", NotificationManager.IMPORTANCE_LOW);
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
        startForeground(NOTIFICATION_ID, new NotificationCompat.Builder(this, "boot_channel")
                .setContentTitle("系统服务正在启动")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .build());
    }


    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.d("BootService", "开始启动主界面...");
        // 延迟 5 秒启动
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try {
                Intent mainIntent = new Intent(BootUpService.this, MainActivity.class);
                mainIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(mainIntent);
            } catch (Exception e) {
                Log.e("BootService", "启动失败", e);
            }
        }, 5000);
        // 延迟任务结束后再停止服务（使用另一个延迟或直接返回而不停止？）
        // 最简单：不停止服务，让系统自行管理（后台服务保留也没大问题）
        // 但为了节省资源，可以再延迟 6 秒停止
        new Handler(Looper.getMainLooper()).postDelayed(this::stopSelf, 6000);
        return START_NOT_STICKY;
    }

    private void launchMainActivity() {
        Log.d("BootService", "权限检查通过，正在启动主界面...");
        Intent mainIntent = new Intent(this, MainActivity.class);
        mainIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(mainIntent);
        // 主界面启动后，服务任务完成，停止自己
        stopSelf();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}