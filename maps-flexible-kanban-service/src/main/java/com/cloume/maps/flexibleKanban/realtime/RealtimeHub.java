package com.cloume.maps.flexibleKanban.realtime;

import com.cloume.maps.flexibleKanban.security.AccessTokenDenylist;
import com.cloume.maps.flexibleKanban.service.AuthTokenService;
import com.cloume.maps.flexibleKanban.utils.JwtUtil;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** One bounded mailbox and one serial writer per authenticated connection. */
@Component
public class RealtimeHub implements LiveFanout {
    private final Set<Client> clients = ConcurrentHashMap.newKeySet();
    private final ThreadPoolExecutor writers;
    private final HttpServletRequest request;
    private final JwtUtil jwt;
    private final AccessTokenDenylist denylist;
    private final long timeoutMs;

    public RealtimeHub(HttpServletRequest request, JwtUtil jwt, AccessTokenDenylist denylist,
            @Value("${kanban.realtime.timeout-ms:0}") long timeoutMs,
            @Value("${kanban.realtime.max-clients:128}") int limit) {
        this.request = request;
        this.jwt = jwt;
        this.denylist = denylist;
        this.timeoutMs = timeoutMs;
        writers = new ThreadPoolExecutor(0, limit, 30, TimeUnit.SECONDS, new SynchronousQueue<>(),
                task -> {
                    Thread thread = new Thread(task, "kanban-sse");
                    thread.setDaemon(true);
                    return thread;
                });
    }

    @Override
    public SseEmitter join(List<String> replay, String status) {
        String token = AuthTokenService.stripBearer(request.getHeader("Authorization"));
        String key = jwt.revokeKey(token);
        long expiry = jwt.expirationOf(token).getTime();
        long remaining = expiry - System.currentTimeMillis();
        if (remaining <= 0) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        Client client = new Client(key, expiry, timeoutMs > 0 ? Math.min(remaining, timeoutMs) : remaining);
        clients.add(client);
        try {
            // Recheck after registration so logout cannot slip between the filter and join.
            if (denylist.isRevoked(key)) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
            writers.execute(() -> client.write(replay, status));
            return client.emitter;
        } catch (RejectedExecutionException full) {
            client.close();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        } catch (RuntimeException ex) {
            client.close();
            throw ex;
        }
    }

    @Override
    public void broadcast(String json) {
        clients.forEach(client -> client.offer(json));
    }

    @EventListener
    public void logout(AuthTokenService.Revoked event) {
        clients.forEach(client -> {
            if (client.key.equals(event.key())) client.close();
        });
    }

    @Scheduled(fixedDelayString = "${kanban.realtime.heartbeat-ms:30000}")
    public void heartbeat() {
        for (Client client : clients) {
            if (denylist.isRevoked(client.key)) client.close();
            else client.offer(PING);
        }
    }

    public int size() { return clients.size(); }

    // ContextClosedEvent precedes the web server's graceful shutdown wait.
    @EventListener(ContextClosedEvent.class)
    @PreDestroy
    void shutdown() {
        clients.forEach(Client::close);
        writers.shutdownNow();
    }

    private static final String PING = "";
    private final class Client {
        final String key;
        final long expiry;
        final SseEmitter emitter;
        final ArrayBlockingQueue<String> pending = new ArrayBlockingQueue<>(128);
        volatile boolean closed;

        Client(String key, long expiry, long timeout) {
            this.key = key;
            this.expiry = expiry;
            emitter = new SseEmitter(timeout);
            emitter.onCompletion(this::close);
            emitter.onTimeout(this::close);
            emitter.onError(error -> close());
        }

        void close() {
            closed = true;
            clients.remove(this);
            pending.clear();
            pending.offer(PING);
        }

        void offer(String json) {
            // Never wait for a slow socket on the publisher thread. Reconnect replays latest state.
            if (!closed && !pending.offer(json)) close();
        }

        boolean active() {
            return !closed && System.currentTimeMillis() < expiry;
        }

        void write(List<String> replay, String status) {
            try {
                for (String body : replay) {
                    if (!active()) return;
                    emitter.send(SseEmitter.event().name("message").data(body));
                }
                if (!active()) return;
                emitter.send(SseEmitter.event().name("status").data(status));
                while (active()) {
                    String body = pending.poll(expiry - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
                    if (body == null || !active()) return;
                    emitter.send(body.isEmpty() ? SseEmitter.event().comment("ping")
                            : SseEmitter.event().name("message").data(body));
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } catch (IOException | IllegalStateException disconnected) {
                return;
            } finally {
                close();
                emitter.complete();
            }
        }
    }
}
