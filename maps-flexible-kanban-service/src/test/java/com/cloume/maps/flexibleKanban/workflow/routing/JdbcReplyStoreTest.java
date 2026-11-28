package com.cloume.maps.flexibleKanban.workflow.routing;

import static com.cloume.maps.flexibleKanban.workflow.routing.ReplyRouter.*;
import static com.cloume.maps.flexibleKanban.workflow.routing.RequestContext.*;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

class JdbcReplyStoreTest {
    @TempDir Path directory;
    private final Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final Identity alice = new Identity("alice", "session-a");

    private JdbcReplyStore store() {
        DriverManagerDataSource source = new DriverManagerDataSource();
        source.setUrl("jdbc:sqlite:" + directory.resolve("reply.db") + "?busy_timeout=10000");
        JdbcReplyStore store = new JdbcReplyStore(source);
        store.initialize();
        return store;
    }

    private ReplyRouter router(JdbcReplyStore store) {
        return new ReplyRouter(
                store,
                new ReplyRouterTest.TestPolicy(),
                (i, s, f) -> {},
                Clock.fixed(now, ZoneOffset.UTC));
    }

    private RequestContext context(String execution) {
        Target target = new Target("app", "page", "widget", "v1");
        return new RequestContext(
                "request-" + execution,
                execution,
                alice,
                new Subscription("tab", alice, target, now.plusSeconds(120)),
                target,
                "binding",
                "calculate",
                "binding-v1",
                Map.of("done", target),
                now.plusSeconds(60));
    }

    @Test
    void survivesConnectionClosureAndNewStoreInstanceWithoutExposingSecrets() {
        JdbcReplyStore original = store();
        ReplyRouter router = router(original);
        Dispatch dispatch = router.register(context("a"), "engine");
        router.accept(
                "a",
                "engine",
                dispatch.capability(),
                new Result("r", 1, Kind.COMPLETED, "done", "{\"value\":14}"));
        JdbcReplyStore reopened = store();
        List<Frame> replay = router(reopened).replay(alice, "tab", "a", 0, 10);
        assertEquals(1, replay.size());
        assertEquals("{\"value\":14}", replay.get(0).result().json());
        assertEquals(context("a"), reopened.transaction("a", tx -> tx.execution().context()));
        assertNotEquals(
                dispatch.capability(),
                reopened.transaction("a", tx -> tx.execution().capabilityHash()));
        router(reopened).revoke(alice, "tab", "a");
        assertThrows(Rejected.class, () -> router(store()).replay(alice, "tab", "a", 0, 10));
    }

    @Test
    void rollsBackFailedTransactionAndPreservesUniqueRequests() {
        JdbcReplyStore db = store();
        ReplyRouter router = router(db);
        router.register(context("a"), "engine");
        assertThrows(Rejected.class, () -> router.register(context("a"), "engine"));
        assertThrows(
                IllegalStateException.class,
                () ->
                        db.transaction(
                                "a",
                                tx -> {
                                    tx.append(new Result("r", 1, Kind.COMPLETED, "done", "{}"));
                                    tx.revoke();
                                    throw new IllegalStateException("abort");
                                }));
        assertTrue(router.replay(alice, "tab", "a", 0, 10).isEmpty());
        assertFalse(db.transaction("a", Transaction::revoked));
    }

    @Test
    void serializesDuplicateCallbacksAcrossIndependentRouters() throws Exception {
        JdbcReplyStore db = store();
        Dispatch dispatch = router(db).register(context("a"), "engine");
        ReplyRouter one = router(db), two = router(store());
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Frame>> tasks =
                    List.of(
                            () ->
                                    one.accept(
                                            "a",
                                            "engine",
                                            dispatch.capability(),
                                            new Result("r", 1, Kind.COMPLETED, "done", "{}")),
                            () ->
                                    two.accept(
                                            "a",
                                            "engine",
                                            dispatch.capability(),
                                            new Result("r", 1, Kind.COMPLETED, "done", "{}")));
            for (Future<Frame> future : executor.invokeAll(tasks))
                assertEquals("r", future.get().result().id());
            assertEquals(1, one.replay(alice, "tab", "a", 0, 10).size());
        } finally {
            executor.shutdownNow();
        }
    }
}
