package com.cloume.maps.flexibleKanban.workflow.routing;

import static com.cloume.maps.flexibleKanban.workflow.routing.ReplyRouter.*;
import static com.cloume.maps.flexibleKanban.workflow.routing.RequestContext.*;

import static org.junit.jupiter.api.Assertions.*;

import com.cloume.maps.flexibleKanban.handler.ScopedHandlerAdapter;
import com.cloume.maps.flexibleKanban.handler.ScopedHandlerAdapter.Confirmation;
import com.cloume.maps.flexibleKanban.handler.ScopedHandlerAdapter.Prepared;
import com.zaxxer.hikari.HikariDataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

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
    void authorizationReadsShareTheOnlyConnectionAndFailedWritesRollBack() {
        try (var source = new HikariDataSource()) {
            source.setJdbcUrl("jdbc:sqlite:" + directory.resolve("nested.db"));
            source.setMaximumPoolSize(1);
            source.setConnectionTimeout(500);
            var tx = new TransactionTemplate(new DataSourceTransactionManager(source));
            var store = new JdbcReplyStore(source, tx);
            store.initialize();
            router(store).register(context("a"), "engine");
            var jdbc = new JdbcTemplate(source);
            var expected = new IllegalStateException("reject");
            var actual =
                    assertThrows(
                            IllegalStateException.class,
                            () ->
                                    store.transaction(
                                            "a",
                                            row -> {
                                                row.revoke();
                                                assertEquals(
                                                        1,
                                                        jdbc.queryForObject(
                                                                "select revoked from"
                                                                    + " workflow_reply_execution",
                                                                Integer.class));
                                                throw expected;
                                            }));
            assertSame(expected, actual);
            assertEquals(
                    0,
                    jdbc.queryForObject(
                            "select revoked from workflow_reply_execution", Integer.class));
        }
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

    @Test
    void queueAndRegistrationRollBackAsOneWrite() {
        var db = store();
        assertThrows(
                RuntimeException.class, () -> db.enqueue(context("new"), "engine", "target", null));
        assertNull(db.findRequest("request-new"));
        db.enqueue(context("new"), "engine", "target", "{}");
        assertEquals(context("new"), store().findRequest("request-new"));
    }

    @Test
    void revocationRemovesOnlyTheUnclaimedInputAcrossRestart() {
        var db = store();
        db.enqueue(context("one"), "engine", "target", "{}");
        db.enqueue(context("two"), "engine", "target", "{}");
        router(db).revoke(alice, "tab", "one");
        store().change(
                        "one",
                        (tx, jdbc) -> {
                            assertTrue(tx.revoked());
                            assertEquals(
                                    "not_sent", ExecutionControl.state(jdbc, "one").dispatch());
                            assertEquals(
                                    List.of("two"),
                                    jdbc.queryForList(
                                            "SELECT execution_id FROM workflow_pending",
                                            String.class));
                            return null;
                        });
    }

    @Test
    void cancellationDoesNotHoldTheCallbackLockOrOverwriteACommittedResult() {
        var db = store();
        var router = router(db);
        var first = router.register(context("first"), "engine");
        var second = router.register(context("second"), "engine");
        for (String id : List.of("first", "second")) {
            db.change(
                    id,
                    (tx, jdbc) -> {
                        jdbc.update("INSERT INTO workflow_dispatch VALUES(?,'accepted')", id);
                        jdbc.update("INSERT INTO workflow_control VALUES(?,'fixed',1,'NONE')", id);
                        return null;
                    });
        }
        var attempts = new java.util.concurrent.atomic.AtomicInteger();
        var reply = new Result("final", 1, Kind.COMPLETED, "done", "{}");
        var engine =
                new ScopedHandlerAdapter.Control() {
                    public boolean canCancel() {
                        return true;
                    }

                    public Confirmation cancel(RequestContext context) {
                        attempts.incrementAndGet();
                        if (context.executionId().equals("first")) {
                            router.accept("first", "engine", first.capability(), reply);
                            return Confirmation.CANCELLED;
                        }
                        throw new IllegalStateException("Lost acknowledgement");
                    }

                    public Confirmation verify(RequestContext context) {
                        return Confirmation.CANCELLED;
                    }
                };
        java.util.function.BiFunction<RequestContext, String, Prepared> resolve =
                (context, ref) -> {
                    assertEquals("fixed", ref);
                    return new Prepared("engine", (c, i, t, r) -> fail("Must not start"), engine);
                };
        var control = new ExecutionControl(db, router, resolve);
        assertEquals("COMPLETED", control.cancel(alice, "tab", "first", false).get("outcome"));
        assertEquals(
                "CANCEL_REQUESTED",
                control.cancel(alice, "tab", "second", false).get("cancellation"));
        var reopened = store();
        var afterRestart = new ExecutionControl(reopened, router(reopened), resolve);
        assertEquals(
                "CANCEL_REQUESTED",
                afterRestart.cancel(alice, "tab", "second", false).get("cancellation"));
        assertEquals("CANCELLED", afterRestart.verify(alice, "tab", "second").get("outcome"));
        assertEquals(
                "CANCELLED",
                afterRestart.cancel(alice, "tab", "second", false).get("cancellation"));
        assertEquals(2, attempts.get());
        assertEquals(
                Code.CONFLICT,
                assertThrows(
                                Rejected.class,
                                () -> router.accept("second", "engine", second.capability(), reply))
                        .code());
    }
}
