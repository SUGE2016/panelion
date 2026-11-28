package com.cloume.maps.flexibleKanban.realtime;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 把已经落账的信封送给当前在线页面。现在是进程内直推。
 */
public interface LiveFanout {

    SseEmitter join();

    void broadcast(String json);

    void send(SseEmitter emitter, String json);
}
