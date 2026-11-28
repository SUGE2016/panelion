package com.cloume.maps.flexibleKanban.config;

import org.springframework.amqp.core.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;


@Configuration
@ConditionalOnBean(RabbitTemplate.class)
public class RabbitMQConfig {
    /**
     * 工作流回写队列
     */
    @Value("${kanban.mq.call-back.queue}")
    public String CALLBACK_QUEUE;
    /**
     * bpmn回调交换机
     */
    @Value("${kanban.mq.call-back.exchange}")
    public String CALLBACK_EXCHANGE;
    /**
     * bpmn回调路由键
     */
    @Value("${kanban.mq.call-back.routing-key}")
    public String CALLBACK_KEY;

    @Value("${kanban.web.rabbitmq.exchange}")
    private String WEB_EXCHANGE;

    @Value("${kanban.web.rabbitmq.queue}")
    private String WEB_QUEUE;

    /**
     * 创建回调队列
     * @return
     */
    @Bean
    public Queue eventCallBackQueue() {
        return new Queue(CALLBACK_QUEUE);
    }

    /**
     * 声明回调交换机
     * @return
     */
    @Bean
    public TopicExchange eventCallBackExchange(){
        return new TopicExchange(CALLBACK_EXCHANGE);
    }

    /**
     * 交换机绑定队列
     * @return
     */
    @Bean
    public Binding eventCallBackBinding(){
        return BindingBuilder.bind(eventCallBackQueue()).to(eventCallBackExchange()).with(CALLBACK_KEY);
    }


    /**
     * 创建前端队列
     * @return
     */
    @Bean
    public Queue webQueue() {
        return new Queue(WEB_QUEUE);
    }

    /**
     * 声明前端交换机
     * @return
     */
    @Bean
    public FanoutExchange webExchange(){
        return new FanoutExchange(WEB_EXCHANGE);
    }

    @Bean
    public Binding webBinding(){
        return BindingBuilder.bind(webQueue()).to(webExchange());
    }

    /** Exclusive queue for kanban-service SSE hub. Not the browser. */
    @Bean
    public Queue realtimeExclusiveQueue() {
        return new AnonymousQueue();
    }

    @Bean
    public Binding realtimeFanoutBinding(Queue realtimeExclusiveQueue) {
        return BindingBuilder.bind(realtimeExclusiveQueue).to(webExchange());
    }

}
