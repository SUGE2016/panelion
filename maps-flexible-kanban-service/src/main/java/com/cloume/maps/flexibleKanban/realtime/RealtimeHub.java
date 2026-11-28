package com.cloume.maps.flexibleKanban.realtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Consumer;

/**
 * Logged-in browser sessions. Fan-out JSON already shaped for Viewer/Creator.
 * 不按固定时长断开。半开连接靠心跳发送失败剔除。
 */
@Component
public class RealtimeHub implements LiveFanout {

    private static final Logger log = LoggerFactory.getLogger(RealtimeHub.class);

    private final long timeoutMs;
    private final Set<SseEmitter> emitters = new CopyOnWriteArraySet<SseEmitter>();

    public RealtimeHub(@Value("${kanban.realtime.timeout-ms:0}") long timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    @Override
    public SseEmitter join() {
        final SseEmitter emitter = timeoutMs <= 0 ? new SseEmitter(0L) : new SseEmitter(timeoutMs);
        emitters.add(emitter);
        emitter.onCompletion(new Runnable() {
            @Override
            public void run() {
                emitters.remove(emitter);
            }
        });
        emitter.onTimeout(new Runnable() {
            @Override
            public void run() {
                emitters.remove(emitter);
            }
        });
        emitter.onError(new Consumer<Throwable>() {
            @Override
            public void accept(Throwable ex) {
                emitters.remove(emitter);
            }
        });
        return emitter;
    }

    @Override
    public void broadcast(String json) {
        for (SseEmitter emitter : emitters) {
            send(emitter, json);
        }
    }

    @Override
    public void send(SseEmitter emitter, String json) {
        if (emitter == null) {
            return;
        }
        try {
            emitter.send(SseEmitter.event().name("message").data(json));
        } catch (Exception ex) {
            drop(emitter);
        }
    }

    /** 心跳：尽早发现已断开的 SSE，防止 emitters 只增不减。间隔见 kanban.realtime.heartbeat-ms。 */
    @Scheduled(fixedDelayString = "${kanban.realtime.heartbeat-ms:30000}")
    public void heartbeat() {
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().comment("ping"));
            } catch (Exception ex) {
                drop(emitter);
            }
        }
    }

    private void drop(SseEmitter emitter) {
        emitters.remove(emitter);
        try {
            emitter.complete();
        } catch (Exception ignored) {
            log.debug("sse complete after send fail", ignored);
        }
    }

    public int size() {
        return emitters.size();
    }
}
