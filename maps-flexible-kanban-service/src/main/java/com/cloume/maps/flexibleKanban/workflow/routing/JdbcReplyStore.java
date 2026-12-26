package com.cloume.maps.flexibleKanban.workflow.routing;

import static com.cloume.maps.flexibleKanban.workflow.routing.ReplyRouter.*;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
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
                    "CREATE TABLE IF NOT EXISTS workflow_reply_result (execution_id VARCHAR(256)"
                        + " NOT NULL, result_id VARCHAR(256) NOT NULL, sequence_number BIGINT NOT"
                        + " NULL, kind VARCHAR(32) NOT NULL, output_name VARCHAR(256) NOT NULL,"
                        + " body TEXT NOT NULL, PRIMARY KEY (execution_id, result_id), UNIQUE"
                        + " (execution_id, sequence_number))");
        } catch (SQLException error) {
            throw failure(error);
        }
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
        try (Connection connection = source.getConnection();
                PreparedStatement sql =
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
                    || (error.getSQLState() != null && error.getSQLState().startsWith("23"))) {
                throw new Rejected(Code.CONFLICT);
            }
            throw failure(error);
        } catch (java.io.IOException error) {
            throw failure(error);
        }
    }

    @Override
    public <T> T transaction(String id, Function<Transaction, T> operation) {
        if (transactions != null) {
            return transactions.execute(
                    status ->
                            new JdbcTemplate(source)
                                    .execute(
                                            (ConnectionCallback<T>)
                                                    connection ->
                                                            locked(connection, id, operation)));
        }
        try (Connection connection = source.getConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = locked(connection, id, operation);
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

        Row(Connection connection, String id) throws SQLException {
            this.connection = connection;
            this.id = id;
            try (PreparedStatement sql =
                    connection.prepareStatement(
                            "SELECT * FROM workflow_reply_execution WHERE execution_id=?")) {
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
                }
            }
        }

        public Execution execution() {
            return execution;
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
            } catch (SQLException error) {
                throw failure(error);
            }
        }
    }

    private static IllegalStateException failure(Exception error) {
        return new IllegalStateException("reply ledger operation failed", error);
    }
}
