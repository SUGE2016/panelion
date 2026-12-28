package com.cloume.maps.flexibleKanban.workflow.routing;

import static com.cloume.maps.flexibleKanban.workflow.routing.RequestContext.*;

import org.springframework.http.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/v2/workflow")
public class ScopedWorkflowController {
    private final ScopedWorkflowService service;
    private final WorkflowTargets targets;
    private final Map<String, Stream> streams = new ConcurrentHashMap<>();

    public ScopedWorkflowController(ScopedWorkflowService service, WorkflowTargets targets) {
        this.service = service;
        this.targets = targets;
    }

    @jakarta.annotation.Resource
    private com.cloume.maps.flexibleKanban.security.EditorDelegation editor;

    @PostMapping("/delegations")
    public Map<String, Object> delegate(
            @RequestHeader("Authorization") String auth, java.security.Principal principal) {
        return editor.issue(principal.getName(), auth);
    }

    @GetMapping("/targets")
    public Map<String, Object> targets(
            @RequestParam(required = false) String appId,
            @RequestParam(required = false) String pageId,
            @RequestParam(required = false) String revision,
            @RequestParam(defaultValue = "0") int cursor,
            @RequestParam(defaultValue = "50") int limit) {
        return targets.list(appId, pageId, revision, cursor, limit);
    }

    public record Subscribe(String appId, String pageId, Boolean receiveShared) {}

    @GetMapping("/subscriptions/{id}/deliveries")
    public Map<String, Object> deliveries(
            @RequestHeader("Authorization") String auth,
            @PathVariable String id,
            @RequestParam(defaultValue = "0") long after) {
        return service.deliveries(service.identity(auth), id, after);
    }

    @PostMapping("/subscriptions")
    public Map<String, Object> subscribe(
            @RequestHeader("Authorization") String auth, @RequestBody Subscribe input) {
        Subscription sub = service.subscribe(auth, input.appId(), input.pageId());
        return Map.of(
                "id",
                sub.id(),
                "appId",
                sub.page().appId(),
                "pageId",
                sub.page().pageId(),
                "revision",
                sub.page().revision(),
                "receiveShared",
                Boolean.TRUE.equals(input.receiveShared()) && service.openChannel(sub),
                "expiresAt",
                sub.expiresAt());
    }

    @DeleteMapping("/subscriptions/{id}")
    public Map<String, Boolean> close(
            @RequestHeader("Authorization") String auth, @PathVariable String id) {
        service.close(service.identity(auth), id);
        return Map.of("closed", true);
    }

    @PostMapping("/requests")
    public ResponseEntity<Map<String, Object>> start(
            @RequestHeader("Authorization") String auth,
            @RequestBody ScopedWorkflowService.Start input) {
        return ResponseEntity.accepted().body(service.start(service.identity(auth), input));
    }

    @PostMapping("/executions/{id}/results")
    public ReplyRouter.Frame callback(
            @PathVariable String id,
            @RequestHeader("X-Panelion-Execution-Key") String key,
            @RequestBody ReplyRouter.Result result) {
        return service.callback(id, key, result);
    }

    @GetMapping("/executions/{id}")
    public Map<String, Object> status(
            @RequestHeader("Authorization") String auth,
            @PathVariable String id,
            @RequestParam("subscription-id") String subscriptionId) {
        return service.status(service.identity(auth), subscriptionId, id);
    }

    @GetMapping("/requests")
    public Map<String, Object> lookup(
            @RequestHeader("Authorization") String auth,
            @RequestParam("subscription-id") String subscription,
            @RequestParam("client-request-id") String clientRequest) {
        return service.lookup(service.identity(auth), subscription, clientRequest);
    }

    public record Cancellation(String subscriptionId, boolean deliveryOnly) {}

    @PostMapping("/executions/{id}/cancellations")
    public Map<String, Object> cancel(
            @RequestHeader("Authorization") String auth,
            @PathVariable String id,
            @RequestBody Cancellation input) {
        return service.cancel(
                service.identity(auth), input.subscriptionId(), id, input.deliveryOnly());
    }

    @PostMapping("/executions/{id}/verifications")
    public Map<String, Object> verify(
            @RequestHeader("Authorization") String auth,
            @PathVariable String id,
            @RequestParam("subscription-id") String subscription) {
        return service.verify(service.identity(auth), subscription, id);
    }

    @GetMapping("/executions/{id}/results")
    public List<ReplyRouter.Frame> results(
            @RequestHeader("Authorization") String auth,
            @PathVariable String id,
            @RequestParam String subscriptionId,
            @RequestParam(defaultValue = "0") long after) {
        return service.results(service.identity(auth), subscriptionId, id, after);
    }

    @GetMapping(value = "/executions/{id}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public synchronized SseEmitter stream(
            @RequestHeader("Authorization") String auth,
            @PathVariable String id,
            @RequestParam String subscriptionId,
            @RequestParam(defaultValue = "0") long after,
            @RequestHeader(value = "Last-Event-ID", required = false) String cursor)
            throws IOException {
        if (cursor != null) after = Long.parseLong(cursor);
        Identity actor = service.identity(auth);
        service.live(actor, subscriptionId, id, after);
        if (streams.size() >= 1024
                || streams.values().stream().filter(s -> s.actor.equals(actor)).count() >= 32)
            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS);
        SseEmitter emitter = new SseEmitter(60000L);
        Stream stream = new Stream(actor, subscriptionId, id, after, emitter);
        String key = UUID.randomUUID().toString();
        emitter.onCompletion(() -> streams.remove(key));
        emitter.onTimeout(() -> streams.remove(key));
        emitter.onError(error -> streams.remove(key));
        emitter.send(
                SseEmitter.event()
                        .name("status")
                        .data(Map.of("type", "status", "connected", true)));
        streams.put(key, stream);
        // Re-read at the next tick, so permissions are checked again immediately before delivery.
        return emitter;
    }

    @Scheduled(fixedDelay = 1000)
    public void poll() {
        streams.forEach(
                (key, stream) -> {
                    try {
                        List<ReplyRouter.Frame> frames =
                                service.live(
                                        stream.actor,
                                        stream.subscription,
                                        stream.execution,
                                        stream.after);
                        for (ReplyRouter.Frame frame : frames) {
                            stream.emitter.send(
                                    SseEmitter.event()
                                            .id(Long.toString(frame.result().sequence()))
                                            .name("result")
                                            .data(frame));
                            stream.after = frame.result().sequence();
                            if (frame.result().kind() != ReplyRouter.Kind.PROGRESS) {
                                streams.remove(key);
                                stream.emitter.complete();
                                break;
                            }
                        }
                        if (frames.isEmpty())
                            stream.emitter.send(SseEmitter.event().comment("keepalive"));
                    } catch (Exception disconnected) {
                        streams.remove(key);
                        stream.emitter.complete();
                    }
                });
    }

    private static final class Stream {
        final Identity actor;
        final String subscription, execution;
        final SseEmitter emitter;
        long after;

        Stream(Identity a, String s, String e, long n, SseEmitter out) {
            actor = a;
            subscription = s;
            execution = e;
            after = n;
            emitter = out;
        }
    }

    @ExceptionHandler(ReplyRouter.Rejected.class)
    public ResponseEntity<Map<String, String>> rejected(ReplyRouter.Rejected error) {
        HttpStatus status =
                switch (error.code()) {
                    case FORBIDDEN -> HttpStatus.FORBIDDEN;
                    case NOT_FOUND -> HttpStatus.NOT_FOUND;
                    case EXPIRED -> HttpStatus.GONE;
                    case RESYNC_REQUIRED, CANCELLATION_UNSUPPORTED, CONFLICT -> HttpStatus.CONFLICT;
                    case INVALID_RESULT -> HttpStatus.UNPROCESSABLE_ENTITY;
                };
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("errorCode", error.code().name()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> invalid(IllegalArgumentException error) {
        return ResponseEntity.badRequest()
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("errorCode", "INVALID_REQUEST"));
    }
}
