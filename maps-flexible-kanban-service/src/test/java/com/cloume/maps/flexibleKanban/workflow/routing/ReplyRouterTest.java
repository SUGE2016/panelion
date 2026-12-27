package com.cloume.maps.flexibleKanban.workflow.routing;

import static com.cloume.maps.flexibleKanban.workflow.routing.ReplyRouter.*;
import static com.cloume.maps.flexibleKanban.workflow.routing.RequestContext.*;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;

class ReplyRouterTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private final MemoryStore store = new MemoryStore();
    private final TestPolicy policy = new TestPolicy();
    private final List<Frame> wire = new ArrayList<>();
    private final Identity alice = new Identity("alice", "session-a");
    private final ReplyRouter router = routerAt(NOW);

    private ReplyRouter routerAt(Instant now) {
        return new ReplyRouter(
                store,
                policy,
                (identity, subscription, frame) -> {
                    assertEquals(identity, subscription.identity());
                    assertEquals(subscription.id(), frame.subscriptionId());
                    wire.add(frame);
                },
                Clock.fixed(now, ZoneOffset.UTC));
    }

    private RequestContext context(String id, Identity actor, String app, String page, String tab) {
        Target source = new Target(app, page, "button", "v1");
        Target output = new Target(app, page, "details", "v1");
        return new RequestContext(
                "request-" + id,
                id,
                actor,
                new Subscription(tab, actor, source, NOW.plusSeconds(120)),
                source,
                "binding",
                "calculate",
                "binding-v1",
                Map.of("orderFound", output),
                NOW.plusSeconds(60));
    }

    private Result result(String id, long seq, Kind kind) {
        return new Result(id, seq, kind, "orderFound", "{\"orderNo\":\"WO-001\"}");
    }

    @Test
    void statusUsesTheSameSubscriptionAndKeepsFinalOutcomesAfterDeadline() {
        var dispatch = router.register(context("done", alice, "app", "page", "tab"), "engine");
        router.register(context("slow", alice, "app", "page", "tab"), "engine");
        assertEquals("PENDING", router.progress(alice, "tab", "done").outcome());
        router.accept("done", "engine", dispatch.capability(), result("p", 1, Kind.PROGRESS));
        assertEquals("PROGRESS", router.progress(alice, "tab", "done").outcome());
        router.accept("done", "engine", dispatch.capability(), result("r", 2, Kind.COMPLETED));
        var later = routerAt(NOW.plusSeconds(61));
        assertEquals("COMPLETED", later.progress(alice, "tab", "done").outcome());
        assertEquals("EXPIRED", later.progress(alice, "tab", "slow").outcome());
        rejected(Code.FORBIDDEN, () -> later.progress(alice, "other", "done"));
        router.revoke(alice, "tab", "done");
        rejected(Code.FORBIDDEN, () -> router.progress(alice, "tab", "done"));
    }

    private void rejected(Code code, Runnable action) {
        assertEquals(code, assertThrows(Rejected.class, action::run).code());
    }

    @Test
    void sendsOnlyToTheOriginatingTabAndServerResolvedOutputWidget() {
        RequestContext first = context("one", alice, "app-a", "page-a", "tab-a");
        List<RequestContext> others =
                List.of(
                        context("two", alice, "app-a", "page-a", "tab-b"),
                        context("three", alice, "app-a", "page-b", "tab-c"),
                        context("four", alice, "app-b", "page-a", "tab-d"),
                        context(
                                "five",
                                new Identity("bob", "session-b"),
                                "app-a",
                                "page-a",
                                "tab-e"));
        Dispatch dispatch = router.register(first, "node-red-a");
        for (RequestContext other : others) router.register(other, "node-red-a");
        Frame received =
                router.accept(
                        "one",
                        "node-red-a",
                        dispatch.capability(),
                        result("r1", 1, Kind.COMPLETED));
        assertEquals(List.of(received), wire);
        assertEquals("details", received.target().widgetId());
        assertEquals("tab-a", received.subscriptionId());
        assertEquals("app-a", received.target().appId());
        assertEquals("page-a", received.target().pageId());
        for (RequestContext other : others) {
            assertTrue(
                    router.replay(
                                    other.identity(),
                                    other.subscription().id(),
                                    other.executionId(),
                                    0,
                                    10)
                            .isEmpty());
            rejected(
                    Code.FORBIDDEN,
                    () -> router.replay(other.identity(), other.subscription().id(), "one", 0, 10));
        }
    }

    @Test
    void requiresExactIdentitySessionAndSubscriptionForHistoryAndReplay() {
        Dispatch d = router.register(context("one", alice, "app", "page", "tab"), "engine");
        router.accept("one", "engine", d.capability(), result("r", 1, Kind.COMPLETED));
        rejected(
                Code.FORBIDDEN,
                () -> router.replay(new Identity("bob", "session-a"), "tab", "one", 0, 10));
        rejected(
                Code.FORBIDDEN,
                () -> router.replay(new Identity("alice", "session-new"), "tab", "one", 0, 10));
        rejected(Code.FORBIDDEN, () -> router.replay(alice, "forged-tab", "one", 0, 10));
        assertEquals(1, router.replay(alice, "tab", "one", 0, 10).size());
    }

    @Test
    void callbackRequiresExecutionCapabilityAndAuthenticatedEngine() {
        Dispatch a = router.register(context("a", alice, "app", "page", "tab"), "engine-a");
        Dispatch b = router.register(context("b", alice, "app", "page", "tab"), "engine-b");
        rejected(
                Code.FORBIDDEN,
                () ->
                        router.accept(
                                "a", "engine-a", b.capability(), result("r", 1, Kind.COMPLETED)));
        rejected(
                Code.FORBIDDEN,
                () ->
                        router.accept(
                                "a", "engine-b", a.capability(), result("r", 1, Kind.COMPLETED)));
        rejected(
                Code.FORBIDDEN,
                () -> router.accept("a", "engine-a", null, result("r", 1, Kind.COMPLETED)));
        assertTrue(wire.isEmpty());
        assertFalse(a.toString().contains(a.capability()));
        assertNotEquals(a.capability(), store.rows.get("a").execution.capabilityHash());
    }

    @Test
    void rejectsForgedResourceRelationshipsAndMutableOutputMappings() {
        Target source = new Target("app", "page", "button", "v1");
        Subscription subscription = new Subscription("tab", alice, source, NOW.plusSeconds(120));
        for (Target wrong :
                List.of(
                        new Target("other", "page", "w", "v1"),
                        new Target("app", "other", "w", "v1"),
                        new Target("app", "page", "w", "v2"))) {
            assertThrows(
                    IllegalArgumentException.class,
                    () ->
                            new RequestContext(
                                    "r",
                                    "e",
                                    alice,
                                    subscription,
                                    source,
                                    "binding",
                                    "calculate",
                                    "b",
                                    Map.of("out", wrong),
                                    NOW.plusSeconds(60)));
        }
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new RequestContext(
                                "r",
                                "e",
                                new Identity("bob", "session-b"),
                                subscription,
                                source,
                                "binding",
                                "calculate",
                                "b",
                                Map.of("out", source),
                                NOW.plusSeconds(60)));
        RequestContext c = context("a", alice, "app", "page", "tab");
        assertThrows(UnsupportedOperationException.class, () -> c.outputs().clear());
        assertThrows(IllegalArgumentException.class, () -> new Target("*", "page", "w", "v1"));
    }

    @Test
    void failsClosedForUnpublishedOrUnauthorizedBindings() {
        policy.execute = false;
        rejected(
                Code.FORBIDDEN,
                () -> router.register(context("a", alice, "app", "page", "tab"), "engine"));
        assertTrue(store.rows.isEmpty());
        policy.execute = true;
        policy.receive = false;
        rejected(
                Code.FORBIDDEN,
                () -> router.register(context("a", alice, "app", "page", "tab"), "engine"));
        assertTrue(store.rows.isEmpty());
    }

    @Test
    void revocationAndPermissionChangesStopCallbacksAndReplay() {
        Dispatch d = router.register(context("a", alice, "app", "page", "tab"), "engine");
        router.accept("a", "engine", d.capability(), result("r", 1, Kind.PROGRESS));
        policy.receive = false;
        rejected(Code.FORBIDDEN, () -> router.replay(alice, "tab", "a", 0, 10));
        rejected(
                Code.FORBIDDEN,
                () ->
                        router.accept(
                                "a", "engine", d.capability(), result("r2", 2, Kind.COMPLETED)));
        policy.receive = true;
        rejected(Code.FORBIDDEN, () -> router.revoke(new Identity("bob", "s"), "tab", "a"));
        router.revoke(alice, "tab", "a");
        rejected(Code.FORBIDDEN, () -> router.replay(alice, "tab", "a", 0, 10));
        rejected(
                Code.FORBIDDEN,
                () ->
                        router.accept(
                                "a", "engine", d.capability(), result("r2", 2, Kind.COMPLETED)));
        assertEquals(1, wire.size());
    }

    @Test
    void expiresCallbacksAndSubscriptionsAtTheirExactDeadline() {
        Dispatch d = router.register(context("a", alice, "app", "page", "tab"), "engine");
        rejected(
                Code.EXPIRED,
                () ->
                        routerAt(NOW.plusSeconds(60))
                                .accept(
                                        "a",
                                        "engine",
                                        d.capability(),
                                        result("r", 1, Kind.COMPLETED)));
        rejected(
                Code.FORBIDDEN,
                () -> routerAt(NOW.plusSeconds(120)).replay(alice, "tab", "a", 0, 10));
        assertTrue(wire.isEmpty());
    }

    @Test
    void checksOutputNamesAndSchemaBeforeSaving() {
        Dispatch d = router.register(context("a", alice, "app", "page", "tab"), "engine");
        rejected(
                Code.INVALID_RESULT,
                () ->
                        router.accept(
                                "a",
                                "engine",
                                d.capability(),
                                new Result("r", 1, Kind.COMPLETED, "undeclared", "{}")));
        policy.schema = false;
        rejected(
                Code.INVALID_RESULT,
                () -> router.accept("a", "engine", d.capability(), result("r", 1, Kind.COMPLETED)));
        assertTrue(store.rows.get("a").results.isEmpty());
    }

    @Test
    void deduplicatesAndPreventsOutOfOrderAndTerminalOverwrite() {
        Dispatch d = router.register(context("a", alice, "app", "page", "tab"), "engine");
        Result progress = result("r1", 2, Kind.PROGRESS);
        router.accept("a", "engine", d.capability(), progress);
        router.accept("a", "engine", d.capability(), progress);
        assertEquals(1, store.rows.get("a").results.size());
        rejected(
                Code.CONFLICT,
                () -> router.accept("a", "engine", d.capability(), result("r1", 3, Kind.PROGRESS)));
        rejected(
                Code.CONFLICT,
                () ->
                        router.accept(
                                "a", "engine", d.capability(), result("old", 1, Kind.PROGRESS)));
        router.accept("a", "engine", d.capability(), result("done", 3, Kind.COMPLETED));
        rejected(
                Code.CONFLICT,
                () -> router.accept("a", "engine", d.capability(), result("late", 4, Kind.FAILED)));
        assertEquals(1, router.replay(alice, "tab", "a", 2, 1).size());
        assertTrue(router.replay(alice, "tab", "a", 3, 1).isEmpty());
        rejected(Code.RESYNC_REQUIRED, () -> router.replay(alice, "tab", "a", 1, 10));
        rejected(Code.RESYNC_REQUIRED, () -> router.replay(alice, "tab", "a", 4, 10));
        rejected(Code.FORBIDDEN, () -> router.replay(alice, "other", "a", 4, 10));
    }

    @Test
    void persistedResultSurvivesDeliveryFailureAndRouterRecreation() {
        ReplyRouter brokenTransport =
                new ReplyRouter(
                        store,
                        policy,
                        (i, s, f) -> {
                            throw new IllegalStateException("disconnected");
                        },
                        Clock.fixed(NOW, ZoneOffset.UTC));
        Dispatch d = brokenTransport.register(context("a", alice, "app", "page", "tab"), "engine");
        assertThrows(
                IllegalStateException.class,
                () ->
                        brokenTransport.accept(
                                "a", "engine", d.capability(), result("r", 1, Kind.COMPLETED)));
        assertEquals(1, routerAt(NOW).replay(alice, "tab", "a", 0, 10).size());
    }

    @Test
    void appendFailureCannotPushAnUncommittedResult() {
        Dispatch d = router.register(context("a", alice, "app", "page", "tab"), "engine");
        store.rows.get("a").failAppend = true;
        assertThrows(
                IllegalStateException.class,
                () -> router.accept("a", "engine", d.capability(), result("r", 1, Kind.COMPLETED)));
        assertTrue(wire.isEmpty());
    }

    @Test
    void concurrentDuplicateCallbacksPersistOneResult() throws Exception {
        Dispatch d = router.register(context("a", alice, "app", "page", "tab"), "engine");
        ExecutorService executor = Executors.newFixedThreadPool(4);
        try {
            List<Callable<Frame>> calls = new ArrayList<>();
            for (int i = 0; i < 20; i++)
                calls.add(
                        () ->
                                router.accept(
                                        "a",
                                        "engine",
                                        d.capability(),
                                        result("r", 1, Kind.COMPLETED)));
            for (Future<Frame> result : executor.invokeAll(calls))
                assertEquals("r", result.get().result().id());
            assertEquals(1, store.rows.get("a").results.size());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void boundsPayloadAndReplayAndRefusesExecutionReplacement() {
        assertThrows(Rejected.class, () -> new Result("r", 0, Kind.COMPLETED, "out", "{}"));
        assertThrows(
                Rejected.class, () -> new Result("r", 1, Kind.COMPLETED, "out", "中".repeat(22000)));
        RequestContext c = context("a", alice, "app", "page", "tab");
        router.register(c, "engine");
        rejected(Code.CONFLICT, () -> router.register(c, "engine"));
        rejected(Code.INVALID_RESULT, () -> router.replay(alice, "tab", "a", -1, 10));
        rejected(Code.INVALID_RESULT, () -> router.replay(alice, "tab", "a", 0, 501));
        rejected(Code.NOT_FOUND, () -> router.replay(alice, "tab", "missing", 0, 10));
    }

    @Test
    void newerCommittedResultPreventsAnOlderPendingLiveSend() {
        Store interleaved =
                new Store() {
                    boolean injected;

                    public void create(Execution execution) {
                        store.create(execution);
                    }

                    public <T> T transaction(String id, Function<Transaction, T> operation) {
                        T value = store.transaction(id, operation);
                        if (value instanceof Frame frame
                                && frame.result().sequence() == 1
                                && !injected) {
                            injected = true;
                            store.transaction(
                                    id,
                                    tx -> {
                                        tx.append(result("new", 2, Kind.COMPLETED));
                                        return null;
                                    });
                        }
                        return value;
                    }
                };
        ReplyRouter delayed =
                new ReplyRouter(
                        interleaved,
                        policy,
                        (i, s, f) -> wire.add(f),
                        Clock.fixed(NOW, ZoneOffset.UTC));
        Dispatch dispatch = delayed.register(context("a", alice, "app", "page", "tab"), "engine");
        delayed.accept("a", "engine", dispatch.capability(), result("old", 1, Kind.PROGRESS));
        assertTrue(wire.isEmpty());
        assertEquals(2, delayed.replay(alice, "tab", "a", 0, 10).size());
    }

    static final class TestPolicy implements Policy {
        boolean execute = true, receive = true, schema = true;

        public boolean canExecute(RequestContext c) {
            return execute;
        }

        public boolean canReceive(Identity i, Subscription s, Target t) {
            return receive;
        }

        public boolean validateOutput(RequestContext c, String name, String json) {
            return schema;
        }
    }

    static final class MemoryStore implements Store {
        final Map<String, Row> rows = new HashMap<>();

        public synchronized void create(Execution e) {
            if (rows.containsKey(e.context().executionId())
                    || rows.values().stream()
                            .anyMatch(
                                    r ->
                                            r.execution
                                                    .context()
                                                    .requestId()
                                                    .equals(e.context().requestId())))
                throw new Rejected(Code.CONFLICT);
            rows.put(e.context().executionId(), new Row(e));
        }

        public synchronized <T> T transaction(String id, Function<Transaction, T> operation) {
            Row row = rows.get(id);
            if (row == null) throw new Rejected(Code.NOT_FOUND);
            return operation.apply(row);
        }
    }

    static final class Row implements Transaction {
        final Execution execution;
        final List<Result> results = new ArrayList<>();
        boolean revoked, failAppend;

        Row(Execution e) {
            execution = e;
        }

        public Execution execution() {
            return execution;
        }

        public boolean revoked() {
            return revoked;
        }

        public void revoke() {
            revoked = true;
        }

        public Result find(String id) {
            return results.stream().filter(r -> r.id().equals(id)).findFirst().orElse(null);
        }

        public List<Result> after(long seq, int limit) {
            return results.stream().filter(r -> r.sequence() > seq).limit(limit).toList();
        }

        public Result latest() {
            return results.isEmpty() ? null : results.get(results.size() - 1);
        }

        public void append(Result r) {
            if (failAppend) throw new IllegalStateException("write failed");
            results.add(r);
        }
    }
}
