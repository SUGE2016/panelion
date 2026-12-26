package com.cloume.maps.flexibleKanban.config;

import static org.junit.jupiter.api.Assertions.*;

import com.zaxxer.hikari.HikariConfig;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Path;
import java.sql.*;
import java.util.concurrent.*;

class SqlitePoolConfigurationTest {
    @TempDir Path root;

    private SqlitePoolConfiguration.SqlitePools database(long timeout) {
        var config = new HikariConfig();
        config.setJdbcUrl("jdbc:sqlite:" + root.resolve("pool.db") + "?busy_timeout=0");
        config.setMaximumPoolSize(4);
        config.setConnectionTimeout(timeout);
        var db = new SqlitePoolConfiguration.SqlitePools(config);
        new JdbcTemplate(db).execute("create table events(id integer primary key)");
        return db;
    }

    @Test
    void waitingWriterAndIndependentReadOnlyTransaction() throws Exception {
        var threads = Executors.newFixedThreadPool(2);
        try (var db = database(3000)) {
            var jdbc = new JdbcTemplate(db);
            var read = new TransactionTemplate(new DataSourceTransactionManager(db));
            read.setReadOnly(true);
            Future<Integer> next;
            try (var first = db.getConnection()) {
                first.setAutoCommit(false);
                first.createStatement().execute("insert into events values(1)");
                var started = new CountDownLatch(1);
                next =
                        threads.submit(
                                () -> {
                                    started.countDown();
                                    return jdbc.update("insert into events values(2)");
                                });
                assertTrue(started.await(1, TimeUnit.SECONDS));
                assertThrows(TimeoutException.class, () -> next.get(100, TimeUnit.MILLISECONDS));
                var result =
                        threads.submit(
                                () ->
                                        read.execute(
                                                status -> {
                                                    assertEquals(
                                                            1,
                                                            jdbc.queryForObject(
                                                                    "pragma query_only",
                                                                    Integer.class));
                                                    return jdbc.queryForObject(
                                                            "select count(*) from events",
                                                            Integer.class);
                                                }));
                assertEquals(0, result.get(1, TimeUnit.SECONDS));
                first.rollback();
            }
            assertEquals(1, next.get(1, TimeUnit.SECONDS));
            assertEquals(2, jdbc.queryForObject("select id from events", Integer.class));
        } finally {
            threads.shutdownNow();
        }
    }

    @Test
    void timeoutDoesNotDisableLaterWrites() throws Exception {
        try (var db = database(300);
                var first = db.getConnection()) {
            var jdbc = new JdbcTemplate(db);
            try (var stmt = first.createStatement()) {
                stmt.execute("select 1");
                try (var other = db.getConnection()) {
                    assertThrows(SQLTransientConnectionException.class, other::createStatement);
                }
            }
            first.close();
            assertEquals(1, jdbc.update("insert into events values(3)"));
        }
    }

    @Test
    void concurrentInserts() throws Exception {
        var threads = Executors.newFixedThreadPool(8);
        try (var db = database(3000)) {
            var jdbc = new JdbcTemplate(db);
            var jobs = new java.util.ArrayList<Future<Integer>>();
            for (int i = 0; i < 64; i++)
                jobs.add(threads.submit(() -> jdbc.update("insert into events default values")));
            for (var job : jobs) assertEquals(1, job.get(5, TimeUnit.SECONDS));
            assertEquals(64, jdbc.queryForObject("select count(*) from events", Integer.class));
        } finally {
            threads.shutdownNow();
        }
    }
}
