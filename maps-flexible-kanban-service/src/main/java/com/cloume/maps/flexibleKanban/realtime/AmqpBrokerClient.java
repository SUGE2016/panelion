package com.cloume.maps.flexibleKanban.realtime;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnBean(RabbitTemplate.class)
@ConditionalOnProperty(name = "kanban.broker.type", havingValue = "amqp", matchIfMissing = true)
public class AmqpBrokerClient implements BrokerClient {

    private final RabbitTemplate rabbitTemplate;
    private final RealtimeHub hub;
    private volatile boolean ready;

    public AmqpBrokerClient(RabbitTemplate rabbitTemplate, RealtimeHub hub) {
        this.rabbitTemplate = rabbitTemplate;
        this.hub = hub;
    }

    @RabbitListener(queues = "#{realtimeExclusiveQueue.name}", ackMode = "AUTO")
    public void onBrokerMessage(String body) {
        ready = true;
        if (body != null && !body.isEmpty()) {
            hub.broadcast(normalize(body));
        }
    }

    /**
     * 入口适配：外部生产方（message-api）还在发 { type: "notice", ... } 这种私有形状。
     * 统一成事件信封 { eventName: "notice", instanceId: "*", data: 原消息 }，前端壳层按普通 listen 处理，不再特判 type。
     */
    static String normalize(String body) {
        try {
            JSONObject obj = JSON.parseObject(body);
            if (obj == null || obj.containsKey("eventName") || !"notice".equals(obj.getString("type"))) {
                return body;
            }
            JSONObject env = new JSONObject();
            env.put("eventName", "notice");
            env.put("instanceId", "*");
            env.put("data", obj);
            return env.toJSONString();
        } catch (Exception e) {
            return body;
        }
    }

    @Override
    public void publish(String exchange, String payload) {
        rabbitTemplate.convertAndSend(exchange, "", payload);
    }

    @Override
    public boolean isReady() {
        return ready;
    }
}
