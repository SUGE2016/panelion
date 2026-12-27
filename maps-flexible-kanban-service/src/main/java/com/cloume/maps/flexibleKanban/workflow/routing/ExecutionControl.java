package com.cloume.maps.flexibleKanban.workflow.routing;

import com.cloume.maps.flexibleKanban.handler.ScopedHandlerAdapter.Confirmation;
import com.cloume.maps.flexibleKanban.handler.ScopedHandlerAdapter.Prepared;
import com.cloume.maps.flexibleKanban.workflow.routing.RequestContext.Identity;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;

/** Only state transitions run under the execution lock. Engine I/O is always outside it. */
final class ExecutionControl {
    private final JdbcReplyStore store;
    private final ReplyRouter router;
    private final BiFunction<RequestContext, String, Prepared> resolve;

    ExecutionControl(
            JdbcReplyStore store,
            ReplyRouter router,
            BiFunction<RequestContext, String, Prepared> resolve) {
        this.store = store;
        this.router = router;
        this.resolve = resolve;
    }

    record State(String dispatch, String destination, String cancellation) {}

    static State state(JdbcTemplate db, String id) {
        var rows =
                db.query(
                        "SELECT d.state,c.destination,c.cancellation,c.claimed_at FROM"
                                + " workflow_reply_execution e LEFT JOIN workflow_dispatch d ON"
                                + " e.execution_id=d.execution_id LEFT JOIN workflow_control c ON"
                                + " e.execution_id=c.execution_id WHERE e.execution_id=?",
                        (rs, n) -> {
                            String value = Objects.requireNonNullElse(rs.getString(1), "unknown");
                            if ("dispatching".equals(value)
                                    && rs.getLong(4) < System.currentTimeMillis() - 30000)
                                value = "unknown";
                            return new State(
                                    value,
                                    rs.getString(2),
                                    Objects.requireNonNullElse(rs.getString(3), "NONE"));
                        },
                        id);
        return rows.isEmpty() ? new State("unknown", null, "NONE") : rows.get(0);
    }

    private record Operation(RequestContext context, State state) {}

    private static boolean terminal(ReplyRouter.Transaction tx) {
        var latest = tx.latest();
        return latest != null && latest.kind() != ReplyRouter.Kind.PROGRESS;
    }

    public Map<String, Object> cancel(
            Identity actor, String subscription, String id, boolean deliveryOnly) {
        Operation work =
                store.change(
                        id,
                        (tx, db) -> {
                            var context = router.control(tx, actor, subscription);
                            var current = state(db, id);
                            if (tx.stopped() || current.cancellation().equals("CANCEL_REQUESTED"))
                                return null;
                            if (terminal(tx)
                                    || current.dispatch().startsWith("error:")
                                    || current.dispatch().equals("rejected"))
                                throw new ReplyRouter.Rejected(ReplyRouter.Code.CONFLICT);
                            if (router.expired(context))
                                throw new ReplyRouter.Rejected(ReplyRouter.Code.EXPIRED);
                            if (db.update("DELETE FROM workflow_pending WHERE execution_id=?", id)
                                    == 1) {
                                db.update(
                                        "UPDATE workflow_dispatch SET state='not_sent' WHERE"
                                                + " execution_id=?",
                                        id);
                                db.update(
                                        "UPDATE workflow_control SET cancellation='CANCELLED' WHERE"
                                                + " execution_id=?",
                                        id);
                                return null;
                            }
                            if (deliveryOnly) {
                                if (current.destination() == null)
                                    db.update(
                                            "INSERT INTO"
                                                + " workflow_control(execution_id,destination,claimed_at,cancellation)"
                                                + " VALUES(?,'legacy',0,'DELIVERY_STOPPED')",
                                            id);
                                else
                                    db.update(
                                            "UPDATE workflow_control SET"
                                                    + " cancellation='DELIVERY_STOPPED' WHERE"
                                                    + " execution_id=?",
                                            id);
                                return null;
                            }
                            if (current.destination() == null)
                                throw new ReplyRouter.Rejected(
                                        ReplyRouter.Code.CANCELLATION_UNSUPPORTED);
                            return new Operation(context, current);
                        });
        if (work != null) {
            var control = resolve.apply(work.context(), work.state().destination()).control();
            if (!control.canCancel())
                throw new ReplyRouter.Rejected(ReplyRouter.Code.CANCELLATION_UNSUPPORTED);
            boolean requested =
                    store.change(
                            id,
                            (tx, db) -> {
                                router.control(tx, actor, subscription);
                                if (terminal(tx))
                                    throw new ReplyRouter.Rejected(ReplyRouter.Code.CONFLICT);
                                if (router.expired(work.context()))
                                    throw new ReplyRouter.Rejected(ReplyRouter.Code.EXPIRED);
                                return db.update(
                                                "UPDATE workflow_control SET"
                                                        + " cancellation='CANCEL_REQUESTED' WHERE"
                                                        + " execution_id=? AND cancellation='NONE'",
                                                id)
                                        == 1;
                            });
            if (requested) {
                Confirmation confirmation;
                try {
                    confirmation = control.cancel(work.context());
                } catch (RuntimeException uncertain) {
                    confirmation = Confirmation.UNKNOWN;
                }
                confirm(actor, subscription, id, confirmation);
            }
        }
        return status(actor, subscription, id);
    }

    public Map<String, Object> verify(Identity actor, String subscription, String id) {
        Operation work =
                store.change(
                        id,
                        (tx, db) -> {
                            var context = router.control(tx, actor, subscription);
                            var current = state(db, id);
                            if (tx.stopped()
                                    || terminal(tx)
                                    || current.destination() == null
                                    || router.expired(context)
                                    || current.dispatch().equals("queued")
                                    || current.dispatch().equals("rejected")
                                    || current.dispatch().startsWith("error:")) return null;
                            if (current.dispatch().equals("accepted")
                                    && current.cancellation().equals("NONE")) return null;
                            return new Operation(context, current);
                        });
        if (work != null) {
            var control = resolve.apply(work.context(), work.state().destination()).control();
            confirm(actor, subscription, id, control.verify(work.context()));
        }
        return status(actor, subscription, id);
    }

    private void confirm(
            Identity actor, String subscription, String id, Confirmation confirmation) {
        if (confirmation == Confirmation.UNKNOWN) return;
        store.change(
                id,
                (tx, db) -> {
                    var context = router.control(tx, actor, subscription);
                    if (tx.stopped() || terminal(tx) || router.expired(context)) return null;
                    if (confirmation == Confirmation.CANCELLED)
                        db.update(
                                "UPDATE workflow_control SET cancellation='CANCELLED' WHERE"
                                        + " execution_id=? AND cancellation='CANCEL_REQUESTED'",
                                id);
                    if (confirmation == Confirmation.ACCEPTED)
                        db.update(
                                "UPDATE workflow_dispatch SET state='accepted' WHERE execution_id=?"
                                        + " AND state IN ('unknown','dispatching')",
                                id);
                    return null;
                });
    }

    public Map<String, Object> status(Identity actor, String subscription, String execution) {
        return store.change(
                execution,
                (tx, db) -> {
                    var progress = router.progress(tx, actor, subscription);
                    var info = state(db, execution);
                    String dispatch = info.dispatch();
                    if (dispatch.startsWith("error:")) dispatch = "rejected";
                    if (dispatch.equals("dispatching") && progress.outcome().equals("EXPIRED"))
                        dispatch = "unknown";
                    String cancellation = info.cancellation();
                    if ("CANCEL_REQUESTED".equals(cancellation)
                            && !Set.of("PENDING", "PROGRESS").contains(progress.outcome()))
                        cancellation = "UNCONFIRMED";
                    return Map.of(
                            "executionId",
                            execution,
                            "dispatch",
                            dispatch,
                            "outcome",
                            info.cancellation().equals("CANCELLED")
                                    ? "CANCELLED"
                                    : progress.outcome(),
                            "cancellation",
                            cancellation,
                            "startConfirmed",
                            dispatch.equals("accepted") || progress.sequence() > 0,
                            "sequence",
                            progress.sequence(),
                            "deadline",
                            progress.deadline().toString());
                });
    }
}
