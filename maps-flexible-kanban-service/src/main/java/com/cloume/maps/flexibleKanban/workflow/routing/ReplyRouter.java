package com.cloume.maps.flexibleKanban.workflow.routing;

import static com.cloume.maps.flexibleKanban.workflow.routing.RequestContext.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Reply-only routing. No global fanout and no client-supplied result destination. The store must
 * serialize each execution transaction and commit before returning. This core is intentionally
 * independent of transport and cannot bypass its mandatory policy.
 */
public final class ReplyRouter {
    private final Store store;
    private final Policy policy;
    private final Delivery delivery;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public ReplyRouter(Store store, Policy policy, Delivery delivery, Clock clock) {
        this.store = Objects.requireNonNull(store);
        this.policy = Objects.requireNonNull(policy);
        this.delivery = Objects.requireNonNull(delivery);
        this.clock = Objects.requireNonNull(clock);
    }

    public enum Kind {
        PROGRESS,
        COMPLETED,
        FAILED
    }

    public enum Code {
        FORBIDDEN,
        EXPIRED,
        CONFLICT,
        INVALID_RESULT,
        CANCELLATION_UNSUPPORTED,
        RESYNC_REQUIRED,
        NOT_FOUND
    }

    public static final class Rejected extends RuntimeException {
        private final Code code;

        public Rejected(Code code) {
            super(code.name());
            this.code = code;
        }

        public Code code() {
            return code;
        }
    }

    /** JSON is held as an immutable string; schema validation belongs to Policy.validateOutput. */
    public record Result(String id, long sequence, Kind kind, String output, String json) {
        public Result {
            requireId(id);
            requireId(output);
            Objects.requireNonNull(kind);
            if (sequence < 1
                    || json == null
                    || json.getBytes(StandardCharsets.UTF_8).length > 65536) {
                throw new Rejected(Code.INVALID_RESULT);
            }
        }
    }

    public record Frame(
            String requestId,
            String executionId,
            String subscriptionId,
            Target target,
            Result result) {}

    /**
     * The capability is for the adapter only. Never serialize this object into a browser receipt.
     */
    public static final class Dispatch {
        private final String executionId;
        private final String capability;

        private Dispatch(String executionId, String capability) {
            this.executionId = executionId;
            this.capability = capability;
        }

        public String executionId() {
            return executionId;
        }

        public String capability() {
            return capability;
        }

        String capabilityHash() {
            return digest(capability);
        }

        @Override
        public String toString() {
            return "Dispatch[executionId=" + executionId + "]";
        }
    }

    public record Execution(RequestContext context, String capabilityHash, String engineIdentity) {
        public Execution {
            Objects.requireNonNull(context);
            requireId(capabilityHash);
            requireId(engineIdentity);
        }
    }

    public interface Policy {
        /** Validate current identity/session, resource ancestry, published revision and binding. */
        boolean canExecute(RequestContext context);

        /**
         * Recheck live resource permissions, session and subscription revocation on every
         * read/send.
         */
        boolean canReceive(Identity identity, Subscription subscription, Target target);

        /** Validate JSON syntax and the output schema fixed by bindingRevision. Fail closed. */
        boolean validateOutput(RequestContext context, String output, String json);
    }

    public interface Store {
        /**
         * Insert only; executionId and requestId must both be unique. Never replace an existing
         * row.
         */
        void create(Execution execution);

        /**
         * Atomic, durable operation with rollback on exception and an execution-scoped write lock.
         */
        <T> T transaction(String executionId, Function<Transaction, T> operation);
    }

    public interface Transaction {
        Execution execution();

        boolean revoked();

        default boolean stopped() {
            return false;
        }

        void revoke();

        Result find(String resultId);

        List<Result> after(long sequence, int limit);

        Result latest();

        void append(Result result);
    }

    public interface Delivery {
        /** Send only to the exact identity and subscription; implementations must not broadcast. */
        void send(Identity identity, Subscription subscription, Frame frame);
    }

    public Dispatch register(RequestContext context, String engineIdentity) {
        checkStart(context);
        Dispatch ticket = ticket(context.executionId());
        store.create(new Execution(context, ticket.capabilityHash(), engineIdentity));
        return ticket;
    }

    void checkStart(RequestContext context) {
        if (!policy.canExecute(context)) throw new Rejected(Code.FORBIDDEN);
        ensureLive(context);
        for (Target target : context.outputs().values()) {
            if (!policy.canReceive(context.identity(), context.subscription(), target)) {
                throw new Rejected(Code.FORBIDDEN);
            }
        }
    }

    Dispatch ticket(String executionId) {
        byte[] secret = new byte[32];
        random.nextBytes(secret);
        String capability = Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        return new Dispatch(executionId, capability);
    }

    /**
     * Authenticated engineIdentity is supplied by the transport, independently of the result body.
     */
    public Frame accept(
            String executionId, String engineIdentity, String capability, Result result) {
        Frame saved =
                store.transaction(
                        executionId,
                        tx -> {
                            Execution execution = existing(tx);
                            RequestContext context = execution.context();
                            if (!execution.engineIdentity().equals(engineIdentity)
                                    || !sameSecret(execution.capabilityHash(), capability)) {
                                throw new Rejected(Code.FORBIDDEN);
                            }
                            if (tx.revoked()) throw new Rejected(Code.FORBIDDEN);
                            if (tx.stopped()) throw new Rejected(Code.CONFLICT);
                            ensureLive(context);
                            if (!policy.canExecute(context)) throw new Rejected(Code.FORBIDDEN);
                            Target target = context.outputs().get(result.output());
                            if (target == null
                                    || !policy.validateOutput(
                                            context, result.output(), result.json())) {
                                throw new Rejected(Code.INVALID_RESULT);
                            }
                            authorize(context.identity(), context, target);
                            Result previous = tx.find(result.id());
                            if (previous != null) {
                                if (!previous.equals(result)) throw new Rejected(Code.CONFLICT);
                                return frame(context, previous);
                            }
                            Result latest = tx.latest();
                            if (latest != null
                                    && (latest.kind() != Kind.PROGRESS
                                            || result.sequence() <= latest.sequence())) {
                                throw new Rejected(Code.CONFLICT);
                            }
                            tx.append(result);
                            return frame(context, result);
                        });
        // Persist before delivery. A failed send is recovered by replay, using the same result ID.
        store.transaction(
                executionId,
                tx -> {
                    RequestContext context = existing(tx).context();
                    authorize(context.identity(), context, saved.target());
                    if (tx.revoked()) throw new Rejected(Code.FORBIDDEN);
                    if (tx.stopped()) return null;
                    Result latest = tx.latest();
                    if (latest != null && saved.result().sequence() == latest.sequence()) {
                        delivery.send(context.identity(), context.subscription(), saved);
                    }
                    return null;
                });
        return saved;
    }

    /**
     * History and SSE replay share this exact authorization path, including subscription ownership.
     */
    public List<Frame> replay(
            Identity reader, String subscriptionId, String executionId, long after, int limit) {
        return replay(reader, subscriptionId, executionId, after, limit, false);
    }

    List<Frame> replay(
            Identity reader,
            String subscriptionId,
            String executionId,
            long after,
            int limit,
            boolean live) {
        if (after < 0 || limit < 1 || limit > 500) throw new Rejected(Code.INVALID_RESULT);
        return store.transaction(
                executionId,
                tx -> {
                    RequestContext context = readable(tx, reader, subscriptionId);
                    if (live && tx.stopped()) throw new Rejected(Code.CONFLICT);
                    // Include the cursor row in the same read. A restored database may no longer
                    // contain the acknowledged result. Sequence numbers need not be consecutive.
                    var rows = after == 0 ? tx.after(0, limit) : tx.after(after - 1, limit + 1);
                    if (after > 0 && (rows.isEmpty() || rows.get(0).sequence() != after))
                        throw new Rejected(Code.RESYNC_REQUIRED);
                    return rows.stream()
                            .skip(after == 0 ? 0 : 1)
                            .map(
                                    result -> {
                                        Frame frame = frame(context, result);
                                        authorize(reader, context, frame.target());
                                        return frame;
                                    })
                            .toList();
                });
    }

    private RequestContext readable(Transaction tx, Identity reader, String subscriptionId) {
        RequestContext context = existing(tx).context();
        if (tx.revoked() || !context.subscription().id().equals(subscriptionId)) {
            throw new Rejected(Code.FORBIDDEN);
        }
        authorize(reader, context, context.source());
        return context;
    }

    RequestContext control(Transaction tx, Identity reader, String subscription) {
        var context = readable(tx, reader, subscription);
        if (!policy.canExecute(context)) throw new Rejected(Code.FORBIDDEN);
        return context;
    }

    public record Progress(String outcome, long sequence, Instant deadline) {}

    public Progress progress(Identity reader, String subscriptionId, String executionId) {
        return store.transaction(executionId, tx -> progress(tx, reader, subscriptionId));
    }

    Progress progress(Transaction tx, Identity reader, String subscriptionId) {
        RequestContext context = readable(tx, reader, subscriptionId);
        Result latest = tx.latest();
        if (latest != null) authorize(reader, context, frame(context, latest).target());
        boolean expired = expired(context);
        boolean pending = latest == null || latest.kind() == Kind.PROGRESS;
        String outcome =
                expired && pending ? "EXPIRED" : latest == null ? "PENDING" : latest.kind().name();
        return new Progress(outcome, latest == null ? 0 : latest.sequence(), context.deadline());
    }

    public void revoke(Identity actor, String subscriptionId, String executionId) {
        store.transaction(
                executionId,
                tx -> {
                    RequestContext context = existing(tx).context();
                    if (!context.identity().equals(actor)
                            || !context.subscription().id().equals(subscriptionId)) {
                        throw new Rejected(Code.FORBIDDEN);
                    }
                    tx.revoke();
                    return null;
                });
    }

    private void authorize(Identity reader, RequestContext context, Target target) {
        if (!context.identity().equals(reader)
                || !clock.instant().isBefore(context.subscription().expiresAt())
                || !policy.canReceive(reader, context.subscription(), target)) {
            throw new Rejected(Code.FORBIDDEN);
        }
    }

    boolean expired(RequestContext context) {
        return !clock.instant().isBefore(context.deadline());
    }

    private void ensureLive(RequestContext context) {
        // RequestContext already enforces deadline <= subscription expiry.
        if (expired(context)) throw new Rejected(Code.EXPIRED);
    }

    private static Execution existing(Transaction tx) {
        if (tx.execution() == null) throw new Rejected(Code.NOT_FOUND);
        return tx.execution();
    }

    private static Frame frame(RequestContext context, Result result) {
        return new Frame(
                context.requestId(),
                context.executionId(),
                context.subscription().id(),
                context.outputs().get(result.output()),
                result);
    }

    private static boolean sameSecret(String expected, String supplied) {
        return supplied != null
                && supplied.length() == 43
                && MessageDigest.isEqual(
                        expected.getBytes(StandardCharsets.US_ASCII),
                        digest(supplied).getBytes(StandardCharsets.US_ASCII));
    }

    private static String digest(String value) {
        try {
            return Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
