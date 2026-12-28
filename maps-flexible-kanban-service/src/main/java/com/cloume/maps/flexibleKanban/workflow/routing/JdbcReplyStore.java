package com.cloume.maps.flexibleKanban.workflow.routing;

import static com.cloume.maps.flexibleKanban.workflow.routing.ReplyRouter.*;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;

import javax.sql.DataSource;

/** Durable reply ledger with execution-scoped database serialization and unique request IDs. */
public final class JdbcReplyStore implements Store {
    private final DataSource source;
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    private final TransactionTemplate transactions;

    public JdbcReplyStore(DataSource source) {
        this(source, null);
    }

    public JdbcReplyStore(DataSource source, TransactionTemplate transactions) {
        this.transactions = transactions;
        this.source = source;
    }

    /** Run through deployment migrations before accepting traffic. Does not touch v1 records. */
    public void initialize() {
        try (Connection connection = source.getConnection();
                Statement sql = connection.createStatement()) {
            sql.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS workflow_reply_execution (execution_id VARCHAR(256)"
                        + " PRIMARY KEY, request_id VARCHAR(256) NOT NULL UNIQUE, context_json TEXT"
                        + " NOT NULL, capability_hash VARCHAR(256) NOT NULL, engine_identity"
                        + " VARCHAR(256) NOT NULL, revoked INTEGER NOT NULL DEFAULT 0)");
            sql.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS workflow_dispatch (execution_id VARCHAR(128)"
                            + " PRIMARY KEY, state VARCHAR(32) NOT NULL)");
            sql.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS workflow_control (execution_id VARCHAR(128) PRIMARY"
                            + " KEY, destination VARCHAR(64) NOT NULL, claimed_at BIGINT NOT NULL,"
                            + " cancellation VARCHAR(32) NOT NULL)");
            sql.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS workflow_channel (subscription_id VARCHAR(128)"
                            + " PRIMARY KEY, last_offset BIGINT NOT NULL)");
            sql.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS workflow_audience (execution_id VARCHAR(128) NOT"
                            + " NULL, subscription_id VARCHAR(128) NOT NULL, PRIMARY"
                            + " KEY(execution_id,subscription_id))");
            sql.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS workflow_inbox (subscription_id VARCHAR(128) NOT"
                        + " NULL, delivery_offset BIGINT NOT NULL, execution_id VARCHAR(128) NOT"
                        + " NULL, sequence_number BIGINT NOT NULL, PRIMARY"
                        + " KEY(subscription_id,delivery_offset))");
            String bodyType =
                    connection.getMetaData().getDatabaseProductName().equals("MySQL")
                            ? "MEDIUMTEXT"
                            : "TEXT";
            sql.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS workflow_pending (execution_id VARCHAR(128) PRIMARY"
                            + " KEY, due_at BIGINT NOT NULL, payload "
                            + bodyType
                            + " NOT NULL)");
            sql.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS workflow_reply_result (execution_id VARCHAR(256)"
                        + " NOT NULL, result_id VARCHAR(256) NOT NULL, sequence_number BIGINT NOT"
                        + " NULL, kind VARCHAR(32) NOT NULL, output_name VARCHAR(256) NOT NULL,"
                        + " body TEXT NOT NULL, PRIMARY KEY (execution_id, result_id), UNIQUE"
                        + " (execution_id, sequence_number))");
        } catch (SQLException error) {
            throw failure(error);
        }
    }

    record Message(long offset, RequestContext context, Result result) {}

    List<Message> inbox(String subscription, long after) {
        return new JdbcTemplate(source)
                .query(
                        "SELECT i.delivery_offset,e.context_json,r.* FROM workflow_inbox i JOIN"
                            + " workflow_reply_execution e ON e.execution_id=i.execution_id JOIN"
                            + " workflow_control c ON c.execution_id=i.execution_id JOIN"
                            + " workflow_reply_result r ON r.execution_id=i.execution_id AND"
                            + " r.sequence_number=i.sequence_number WHERE i.subscription_id=? AND"
                            + " i.delivery_offset>? AND e.revoked=0 AND c.cancellation='NONE' ORDER"
                            + " BY i.delivery_offset LIMIT 50",
                        (rs, n) -> {
                            try {
                                return new Message(
                                        rs.getLong("delivery_offset"),
                                        json.readValue(
                                                rs.getString("context_json"), RequestContext.class),
                                        new Result(
                                                rs.getString("result_id"),
                                                rs.getLong("sequence_number"),
                                                Kind.valueOf(rs.getString("kind")),
                                                rs.getString("output_name"),
                                                rs.getString("body")));
                            } catch (java.io.IOException e) {
                                throw failure(e);
                            }
                        },
                        subscription,
                        after);
    }

    public RequestContext findRequest(String requestId) {
        try (Connection connection = source.getConnection();
                PreparedStatement sql =
                        connection.prepareStatement(
                                "SELECT context_json FROM workflow_reply_execution WHERE"
                                        + " request_id=?")) {
            sql.setString(1, requestId);
            try (ResultSet rows = sql.executeQuery()) {
                return rows.next() ? json.readValue(rows.getString(1), RequestContext.class) : null;
            }
        } catch (SQLException | java.io.IOException error) {
            throw failure(error);
        }
    }

    @Override
    public void create(Execution execution) {
        atomic(
                connection -> {
                    insert(connection, execution);
                    return null;
                });
    }

    private void insert(Connection connection, Execution execution) throws SQLException {
        try (PreparedStatement sql =
                connection.prepareStatement(
                        "INSERT INTO workflow_reply_execution"
                            + " (execution_id,request_id,context_json,capability_hash,engine_identity)"
                            + " VALUES (?,?,?,?,?)")) {
            sql.setString(1, execution.context().executionId());
            sql.setString(2, execution.context().requestId());
            sql.setString(3, json.writeValueAsString(execution.context()));
            sql.setString(4, execution.capabilityHash());
            sql.setString(5, execution.engineIdentity());
            sql.executeUpdate();
        } catch (SQLException error) {
            if (error.getErrorCode() == 19
                    || (error.getSQLState() != null && error.getSQLState().startsWith("23")))
                throw new Rejected(Code.CONFLICT);
            throw error;
        } catch (java.io.IOException error) {
            throw failure(error);
        }
    }

    private static JdbcTemplate session(Connection connection) {
        return new JdbcTemplate(new SingleConnectionDataSource(connection, true));
    }

    /** Record the intent without storing a reusable callback secret. */
    void enqueue(RequestContext context, String engine, String destination, String payload) {
        enqueue(context, engine, destination, payload, java.util.Set.of());
    }

    void enqueue(
            RequestContext context,
            String engine,
            String destination,
            String payload,
            java.util.Set<String> pages) {
        atomic(
                connection -> {
                    insert(connection, new Execution(context, "pending", engine));
                    var db = session(connection);
                    String id = context.executionId();
                    // Resolve the audience exactly once, including for retried or recovered
                    // dispatches.
                    for (String page : pages) {
                        db.update(
                                "INSERT INTO workflow_audience(execution_id,subscription_id) SELECT"
                                    + " ?,s.id FROM workflow_subscription s JOIN workflow_channel c"
                                    + " ON c.subscription_id=s.id WHERE s.app_id=? AND s.page_id=?"
                                    + " AND s.revision=? AND s.id<>? AND s.revoked=0 AND"
                                    + " s.expires_at>?",
                                id,
                                context.source().appId(),
                                page,
                                context.source().revision(),
                                context.subscription().id(),
                                System.currentTimeMillis());
                    }
                    db.update(
                            "INSERT INTO workflow_dispatch(execution_id,state) VALUES(?,'queued')",
                            id);
                    db.update(
                            "INSERT INTO"
                                + " workflow_control(execution_id,destination,claimed_at,cancellation)"
                                + " VALUES(?,?,0,'NONE')",
                            id,
                            destination);
                    db.update(
                            "INSERT INTO workflow_pending(execution_id,due_at,payload)"
                                    + " VALUES(?,?,?)",
                            id,
                            System.currentTimeMillis() + 5000,
                            payload);
                    return null;
                });
    }

    /**
     * Lifecycle changes share the same per-execution lock as callback validation and persistence.
     */
    <T> T change(String id, BiFunction<Transaction, JdbcTemplate, T> action) {
        return atomic(
                connection -> locked(connection, id, tx -> action.apply(tx, session(connection))));
    }

    @Override
    public <T> T transaction(String id, Function<Transaction, T> operation) {
        return atomic(connection -> locked(connection, id, operation));
    }

    private <T> T atomic(ConnectionCallback<T> work) {
        if (transactions != null)
            return transactions.execute(status -> new JdbcTemplate(source).execute(work));
        try (Connection connection = source.getConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = work.doInConnection(connection);
                connection.commit();
                return result;
            } catch (RuntimeException | SQLException error) {
                try {
                    connection.rollback();
                } catch (SQLException rollback) {
                    error.addSuppressed(rollback);
                }
                if (error instanceof RuntimeException runtime) throw runtime;
                throw failure(error);
            }
        } catch (SQLException error) {
            throw failure(error);
        }
    }

    private <T> T locked(Connection connection, String id, Function<Transaction, T> operation)
            throws SQLException {
        // A write lock also works on SQLite, which does not implement SELECT FOR UPDATE.
        try (PreparedStatement lock =
                connection.prepareStatement(
                        "UPDATE workflow_reply_execution SET revoked=revoked WHERE"
                                + " execution_id=?")) {
            lock.setString(1, id);
            if (lock.executeUpdate() != 1) throw new Rejected(Code.NOT_FOUND);
        }
        Row row = new Row(connection, id);
        return operation.apply(row);
    }

    private final class Row implements Transaction {
        private final Connection connection;
        private final String id;
        private final Execution execution;
        private boolean revoked;
        private final boolean stopped;

        Row(Connection connection, String id) throws SQLException {
            this.connection = connection;
            this.id = id;
            try (PreparedStatement sql =
                    connection.prepareStatement(
                            "SELECT e.*, c.cancellation FROM workflow_reply_execution e LEFT JOIN"
                                    + " workflow_control c ON e.execution_id=c.execution_id WHERE"
                                    + " e.execution_id=?")) {
                sql.setString(1, id);
                try (ResultSet row = sql.executeQuery()) {
                    if (!row.next()) throw new Rejected(Code.NOT_FOUND);
                    try {
                        execution =
                                new Execution(
                                        json.readValue(
                                                row.getString("context_json"),
                                                RequestContext.class),
                                        row.getString("capability_hash"),
                                        row.getString("engine_identity"));
                    } catch (java.io.IOException error) {
                        throw failure(error);
                    }
                    revoked = row.getInt("revoked") != 0;
                    String state = row.getString("cancellation");
                    stopped = "CANCELLED".equals(state) || "DELIVERY_STOPPED".equals(state);
                }
            }
        }

        public Execution execution() {
            return execution;
        }

        public boolean stopped() {
            return stopped;
        }

        public boolean revoked() {
            return revoked;
        }

        public void revoke() {
            try (PreparedStatement sql =
                    connection.prepareStatement(
                            "UPDATE workflow_reply_execution SET revoked=1 WHERE execution_id=?")) {
                sql.setString(1, id);
                sql.executeUpdate();
                var db = session(connection);
                if (db.update("DELETE FROM workflow_pending WHERE execution_id=?", id) == 1)
                    db.update(
                            "UPDATE workflow_dispatch SET state='not_sent' WHERE execution_id=?",
                            id);
                revoked = true;
            } catch (SQLException error) {
                throw failure(error);
            }
        }

        public Result find(String resultId) {
            List<Result> rows = query(" AND result_id=?", resultId, 1);
            return rows.isEmpty() ? null : rows.get(0);
        }

        public List<Result> after(long sequence, int limit) {
            return query(" AND sequence_number>? ORDER BY sequence_number", sequence, limit);
        }

        public Result latest() {
            List<Result> rows = query(" ORDER BY sequence_number DESC", null, 1);
            return rows.isEmpty() ? null : rows.get(0);
        }

        private List<Result> query(String suffix, Object parameter, int limit) {
            try (PreparedStatement sql =
                    connection.prepareStatement(
                            "SELECT * FROM workflow_reply_result WHERE execution_id=?" + suffix)) {
                sql.setString(1, id);
                if (parameter != null) sql.setObject(2, parameter);
                sql.setMaxRows(limit);
                List<Result> result = new ArrayList<>();
                try (ResultSet rows = sql.executeQuery()) {
                    while (rows.next())
                        result.add(
                                new Result(
                                        rows.getString("result_id"),
                                        rows.getLong("sequence_number"),
                                        Kind.valueOf(rows.getString("kind")),
                                        rows.getString("output_name"),
                                        rows.getString("body")));
                }
                return result;
            } catch (SQLException error) {
                throw failure(error);
            }
        }

        public void append(Result result) {
            try (PreparedStatement sql =
                    connection.prepareStatement(
                            "INSERT INTO workflow_reply_result"
                                + " (execution_id,result_id,sequence_number,kind,output_name,body)"
                                + " VALUES (?,?,?,?,?,?)")) {
                sql.setString(1, id);
                sql.setString(2, result.id());
                sql.setLong(3, result.sequence());
                sql.setString(4, result.kind().name());
                sql.setString(5, result.output());
                sql.setString(6, result.json());
                sql.executeUpdate();
                // Lock in deterministic order. Offsets and results commit together; a slower
                // concurrent callback cannot be skipped by an already advanced reader.
                var db = session(connection);
                for (String sub :
                        db.queryForList(
                                "SELECT subscription_id FROM workflow_audience WHERE execution_id=?"
                                        + " ORDER BY subscription_id",
                                String.class,
                                id)) {
                    db.update(
                            "UPDATE workflow_channel SET last_offset=last_offset+1 WHERE"
                                    + " subscription_id=?",
                            sub);
                    db.update(
                            "INSERT INTO"
                                + " workflow_inbox(subscription_id,delivery_offset,execution_id,sequence_number)"
                                + " SELECT subscription_id,last_offset,?,? FROM workflow_channel"
                                + " WHERE subscription_id=?",
                            id,
                            result.sequence(),
                            sub);
                }
            } catch (SQLException error) {
                throw failure(error);
            }
        }
    }

    private static IllegalStateException failure(Exception error) {
        return new IllegalStateException("reply ledger operation failed", error);
    }
}
