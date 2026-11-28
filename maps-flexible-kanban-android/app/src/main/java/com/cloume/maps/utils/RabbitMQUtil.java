package com.cloume.maps.utils;

import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;

import com.cloume.maps.service.RabbitMQClient;
import com.rabbitmq.client.AlreadyClosedException;

import org.json.JSONException;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeoutException;

/**
 * Created by Harry on 2017/8/17
 */
public class RabbitMQUtil {
    private static final String TAG = RabbitMQUtil.class.getSimpleName();
    private static RabbitMQUtil singleton;
    private RabbitMQClient rabbitMQ;
    private ExecutorService executor;
    private static long lastHeartbeatTime = 0;
    public static final long HEARTBEAT_INTERVAL = 5 * 60 * 1000; // 5分钟

    /**
     * 建议：
     * 在application中关闭或者在结束工作时关闭
     */
    public static void initService(String hostIp, int port, String username, String password) {
        RabbitMQClient.SERVICE_HOST_IP = hostIp;
        RabbitMQClient.SERVICE_PORT = port;
        RabbitMQClient.SERVICE_USERNAME = username;
        RabbitMQClient.SERVICE_PASSWORD = password;
    }

    public static void initExchange(@NonNull String name, String type) {
        if (!TextUtils.isEmpty(name)) {
            RabbitMQClient.EXCHANGE_NAME = name;
        } else {
            throw new NullPointerException("转换器名称不能为空");
        }
        if ("fanout".equals(type) || "direct".equals(type) || "topic".equals(type) || "headers".equals(type)) {
            RabbitMQClient.EXCHANGE_TYPE = type;
        } else {
            throw new NullPointerException("转换器类型不正确");
        }
    }


    private RabbitMQUtil() {
        rabbitMQ = RabbitMQClient.getInstance();
        executor = Executors.newSingleThreadExecutor();  //根据项目需要设置常用线程个数
    }

    public static RabbitMQUtil getInstance() {
        if (singleton == null) {
            synchronized (RabbitMQClient.class) {
                if (singleton == null) {
                    singleton = new RabbitMQUtil();
                }
            }
        }
        return singleton;
    }

    public void initQueue(final String queueName, final String exchange) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    rabbitMQ.initQueue(queueName, exchange);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        });
    }

    public void sendQueueMessage(final String message, final String queueName, final SendMessageListener listener) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    rabbitMQ.sendQueueMessage(message, queueName);
                    if (listener != null) listener.sendMessage(true);
                } catch (IOException | TimeoutException | AlreadyClosedException e) {
                    e.printStackTrace();
                    if (listener != null) listener.sendMessage(false);
                }
            }
        });

    }

    public void sendRoutingKeyMessage(final String message, final String routingKey, final SendMessageListener listener) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    rabbitMQ.sendRoutingKeyMessage(message, routingKey);
                    if (listener != null) listener.sendMessage(true);
                } catch (IOException | TimeoutException | AlreadyClosedException e) {
                    e.printStackTrace();
                    if (listener != null) listener.sendMessage(false);
                }
            }
        });
    }

    public void sendQueueRoutingKeyMessage(final String message, final String routingKey, @NonNull final String exchangeName,
                                           final String exchangeType, final SendMessageListener listener) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    // FIXME: 2017/12/13 不明白为什么发送消息是在线程池中进行，然后下一步是在该线程中执行？怎么可以返回结果呢
                    rabbitMQ.sendQueueRoutingKeyMessage(message, routingKey, exchangeName, exchangeType);
                    if (listener != null) listener.sendMessage(true);
                } catch (IOException | TimeoutException | AlreadyClosedException e) {
                    e.printStackTrace();
                    if (listener != null) listener.sendMessage(false);
                }
            }
        });
    }

    public void receiveQueueMessage(final String queueName, final ReceiveMessageListener listener) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                while (singleton != null) {
                    try {
                        rabbitMQ.receiveQueueMessage(queueName, new RabbitMQClient.ResponseListener() {

                            @Override
                            public void receive(String message) throws JSONException {
                                if (listener != null) listener.receiveMessage(message);
                            }

                        });
                        break;
                    } catch (IOException | TimeoutException | AlreadyClosedException e) {
                        e.printStackTrace();
                        Log.d(TAG, "未连接到-" + queueName + "-----5秒后自动重连");
                        SystemClock.sleep(5000);
                    }
                }
            }
        });
    }

    public void receiveRoutingKeyMessage(final String routingKey, final ReceiveMessageListener listener) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                while (singleton != null) {
                    try {
                        rabbitMQ.receiveRoutingKeyMessage(routingKey, new RabbitMQClient.ResponseListener() {
                            @Override
                            public void receive(String message) throws JSONException {
                                if (listener != null) listener.receiveMessage(message);
                            }
                        });
                        break;
                    } catch (IOException | TimeoutException | AlreadyClosedException e) {
                        e.printStackTrace();
                        Log.d(TAG, "未连接到-" + routingKey + "------5秒后自动重连");
                        SystemClock.sleep(5000);  //等待五秒
                    }
                }
            }
        });
    }

    public void receiveQueueRoutingKeyMessage(final String queueName, final String routingKey, final ReceiveMessageListener listener) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                while (singleton != null) {
                    try {
                        rabbitMQ.receiveQueueRoutingKeyMessage(queueName, routingKey, new RabbitMQClient.ResponseListener() {
                            @Override
                            public void receive(String message) throws JSONException {
                                if (listener != null) listener.receiveMessage(message);
                            }

                        });
                        break;
                    } catch (IOException | TimeoutException | AlreadyClosedException e) {
                        e.printStackTrace();
                        Log.d(TAG, "未连接到-" + routingKey + "------5秒后自动重连");
                        SystemClock.sleep(5000);  //等待五秒
                    }
                }

            }
        });

    }

    public void receiveQueueRoutingKeyMessage(final String queueName, final String routingKey, final String exchangeName,
                                              final String exchangeType, final ReceiveMessageListener listener) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                while (singleton != null) {
                    try {
                        rabbitMQ.receiveQueueRoutingKeyMessage(queueName, routingKey, exchangeName, exchangeType, new RabbitMQClient.ResponseListener() {
                            @Override
                            public void receive(String message) throws JSONException {
                                if (listener != null) listener.receiveMessage(message);
                            }

                        });
                        break;
                    } catch (IOException | TimeoutException | AlreadyClosedException e) {
                        e.printStackTrace();
                        Log.d(TAG, "未连接到-" + routingKey + "------5秒后自动重连");
                        SystemClock.sleep(5000);  //等待五秒
                    }
                }

            }
        });

    }

    /**
     * 建议：
     * 在application中关闭或者在结束工作时关闭
     */
    public void close() {
        rabbitMQ.close();
        executor.shutdownNow();
        singleton = null;
        Log.d(TAG, "关闭RabbitMQ");
    }

    public interface ReceiveMessageListener {
        void receiveMessage(String message) throws JSONException;
    }

    public interface SendMessageListener {
        void sendMessage(boolean isSuccess);
    }

    public static void sendHeartbeat() {
        try {
            // 发送心跳消息
            String heartbeatMsg = "{\"type\":\"heartbeat\",\"timestamp\":" + System.currentTimeMillis() + "}";
            RabbitMQUtil.getInstance().sendQueueMessage(heartbeatMsg, "heartbeat_queue", success -> {
                if (success) {
                    lastHeartbeatTime = System.currentTimeMillis();
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "心跳发送失败", e);
        }
    }

    public static boolean isConnectionAlive() {
        return System.currentTimeMillis() - lastHeartbeatTime < HEARTBEAT_INTERVAL * 2;
    }

}