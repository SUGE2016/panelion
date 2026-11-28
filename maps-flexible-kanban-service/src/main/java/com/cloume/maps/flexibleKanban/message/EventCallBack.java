package com.cloume.maps.flexibleKanban.message;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.workflow.WorkflowResultPublisher;
import lombok.extern.log4j.Log4j2;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Component;

import jakarta.annotation.Resource;

@Log4j2
@Component
@ConditionalOnBean(RabbitTemplate.class)
public class EventCallBack {

    @Resource
    private WorkflowResultPublisher resultPublisher;

    @RabbitListener(queues = "event-call-back", ackMode = "AUTO")
    public void eventCallBackReceiver(String msg) {
        log.info("workflow amqp callback: {}", msg);
        resultPublisher.publish(JSONObject.parseObject(msg));
    }
}
