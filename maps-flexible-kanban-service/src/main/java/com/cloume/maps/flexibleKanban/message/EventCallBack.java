package com.cloume.maps.flexibleKanban.message;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.workflow.WorkflowResultPublisher;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import jakarta.annotation.Resource;

@Component
@ConditionalOnProperty(name = "kanban.broker.enabled", havingValue = "true")
public class EventCallBack {

    @Resource
    private WorkflowResultPublisher resultPublisher;

    @RabbitListener(queues = "${kanban.mq.call-back.queue}", ackMode = "AUTO")
    public void eventCallBackReceiver(String msg) {
        resultPublisher.publish(JSONObject.parseObject(msg));
    }
}
