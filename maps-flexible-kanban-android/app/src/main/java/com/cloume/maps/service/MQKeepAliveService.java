// MQKeepAliveService.java
package com.cloume.maps.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.cloume.maps.R;
import com.cloume.maps.common.Constants;
import com.cloume.maps.utils.RabbitMQUtil;
public class MQKeepAliveService extends Service {
    private static final String TAG = "MQKeepAliveService";

    private static volatile MQConnectionCallback callback;
    private PowerManager.WakeLock wakeLock;
    private Handler reconnectHandler = new Handler(Looper.getMainLooper());
    private Runnable reconnectRunnable;
    private String androidId;

    private Handler heartbeatHandler = new Handler(Looper.getMainLooper());
    private Runnable heartbeatRunnable;
    private BroadcastReceiver networkReceiver;
    @Override
    public void onCreate() {
        super.onCreate();
        androidId = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
        initForegroundNotification();
        initWakeLock();
        initReconnectHandler();
        initHeartbeat();
        registerNetworkReceiver();
    }

    private void initWakeLock() {
        PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "MyApp::MQTTWakeLock"
        );
        wakeLock.setReferenceCounted(false);
    }

    private void initForegroundNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    "mq_channel",
                    "MQ连接保持",
                    NotificationManager.IMPORTANCE_LOW
            );
            getSystemService(NotificationManager.class).createNotificationChannel(channel);

            Notification notification = new NotificationCompat.Builder(this, "mq_channel")
                    .setContentTitle("消息服务运行中")
                    .setContentText("保持MQTT连接活跃")
                    .setSmallIcon(R.drawable.ic_launcher_background)
                    .build();

            startForeground(1, notification);
        }
    }

    private void initReconnectHandler() {
        reconnectRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isConnected()) {
                    Log.d(TAG, "尝试重新连接MQ...");
                    connectToRabbitMQ();
                }
                // 每30秒检查一次连接
                reconnectHandler.postDelayed(this, 30 * 1000);
            }
        };
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // 获取WakeLock保持CPU运行
        if (wakeLock != null && !wakeLock.isHeld()) {
            wakeLock.acquire();
        }

        // 初始化MQ连接
        connectToRabbitMQ();

        // 启动重连检查
        reconnectHandler.post(reconnectRunnable);
        // 启动心跳
        heartbeatHandler.post(heartbeatRunnable);

        return START_STICKY;
    }

    private void connectToRabbitMQ() {
        try {
            RabbitMQUtil.initService(Constants.MQ_HOST, Constants.MQ_PORT,
                    Constants.MQ_USERNAME, Constants.MQ_PASSWORD);

            RabbitMQUtil.getInstance().initQueue(Constants.QUEUES_NAME + androidId,
                    Constants.EXCHANGE_NAME);

            // 开始监听队列
            listenToQueue();

            notifyConnectionSuccess();

        } catch (Exception e) {
            Log.e(TAG, "MQ连接失败", e);
            notifyConnectionFailure(e.getMessage());
        }
    }

    private void listenToQueue() {
        RabbitMQUtil.getInstance().receiveQueueRoutingKeyMessage(
                Constants.QUEUES_NAME + androidId,
                Constants.QUEUES_NAME + androidId,
                Constants.EXCHANGE_NAME,
                Constants.TOPIC,
                message -> {
                    // 处理接收到的消息
                    handleMQMessage(message);
                });
    }

    private void handleMQMessage(String message) {
        // 这里可以添加消息处理逻辑
        Log.d(TAG, "收到MQ消息: " + message);

        // 通知主Activity处理消息
        notifyNewMessage(message);
    }

    private void notifyNewMessage(String message) {
        Intent intent = new Intent("MQ_NEW_MESSAGE").setPackage(getPackageName());
        intent.putExtra("message", message);
        sendBroadcast(intent);
    }

    private boolean isConnected() {
        // 实现MQ连接状态检查逻辑
        return RabbitMQUtil.getInstance() != null; // 简化实现，实际应检查连接状态
    }

    @Override
    public void onDestroy() {
        super.onDestroy();

        // 释放资源
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }

        if (reconnectHandler != null && reconnectRunnable != null) {
            reconnectHandler.removeCallbacks(reconnectRunnable);
        }

        callback = null;

        // 关闭MQ连接
        if (RabbitMQUtil.getInstance() != null) {
            RabbitMQUtil.getInstance().close();
        }
        // 停止心跳
        if (heartbeatHandler != null && heartbeatRunnable != null) {
            heartbeatHandler.removeCallbacks(heartbeatRunnable);
        }
        // 取消注册网络接收器
        if (networkReceiver != null) {
            unregisterReceiver(networkReceiver);
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    public static void setConnectionCallback(MQConnectionCallback cb) {
        callback = cb;
    }

    private void notifyConnectionSuccess() {
        if (callback != null) {
            new Handler(Looper.getMainLooper()).post(() -> {
                callback.onConnectionSuccess();
            });
        }
    }

    private void notifyConnectionFailure(String error) {
        if (callback != null) {
            new Handler(Looper.getMainLooper()).post(() -> {
                callback.onConnectionFailure(error);
            });
        }
    }
    private void registerNetworkReceiver() {
        networkReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                ConnectivityManager cm = (ConnectivityManager) context.getSystemService(CONNECTIVITY_SERVICE);
                NetworkInfo activeNetwork = cm.getActiveNetworkInfo();
                if (activeNetwork != null && activeNetwork.isConnected()) {
                    // 网络恢复，尝试重新连接
                    connectToRabbitMQ();
                }
            }
        };

        IntentFilter filter = new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION);
        registerReceiver(networkReceiver, filter);
    }

    private void initHeartbeat() {
        heartbeatRunnable = new Runnable() {
            @Override
            public void run() {
                if (isConnected()) {
                    //RabbitMQUtil.sendHeartbeat(); //停止向mq发送心跳数据；暂时没有人消费该数据
                }
                heartbeatHandler.postDelayed(this, RabbitMQUtil.HEARTBEAT_INTERVAL);
            }
        };
    }

}