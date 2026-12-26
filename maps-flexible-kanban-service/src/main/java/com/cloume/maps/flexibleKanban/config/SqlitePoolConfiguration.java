package com.cloume.maps.flexibleKanban.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.LazyConnectionDataSourceProxy;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Connection;

import javax.sql.DataSource;

/** One local writer. Explicit read-only transactions can use independent SQLite sessions. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        name = "spring.datasource.driver-class-name",
        havingValue = "org.sqlite.JDBC")
@EnableConfigurationProperties(DataSourceProperties.class)
public class SqlitePoolConfiguration {

    @Bean
    @ConfigurationProperties("spring.datasource.hikari")
    HikariConfig sqliteSettings(DataSourceProperties properties) {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(properties.determineUrl());
        config.setDriverClassName(properties.determineDriverClassName());
        return config;
    }

    @Bean(destroyMethod = "close")
    SqlitePools dataSource(HikariConfig settings) {
        return new SqlitePools(settings);
    }

    static final class SqlitePools extends LazyConnectionDataSourceProxy implements AutoCloseable {
        private final HikariDataSource writer;
        private final HikariDataSource readers;

        SqlitePools(HikariConfig settings) {
            int limit = Math.max(1, settings.getMaximumPoolSize());
            writer = pool(settings, 1, false);
            String url = settings.getJdbcUrl();
            boolean memory = url.contains(":memory:") || url.contains("mode=memory");
            readers = !memory && limit > 1 ? pool(settings, limit - 1, true) : null;
            setTargetDataSource(writer);
            if (readers != null) setReadOnlyDataSource(readers);
            setDefaultAutoCommit(true);
            setDefaultTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
            afterPropertiesSet();
        }

        private static HikariDataSource pool(HikariConfig settings, int size, boolean readOnly) {
            HikariDataSource pool = new HikariDataSource();
            settings.copyStateTo(pool);
            pool.setMaximumPoolSize(size);
            pool.setMinimumIdle(Math.min(size, Math.max(0, settings.getMinimumIdle())));
            if (readOnly) {
                if (settings.getPoolName() != null)
                    pool.setPoolName(settings.getPoolName() + "-read");
                pool.setConnectionInitSql("PRAGMA query_only=ON");
            }
            return pool;
        }

        @Override
        public DataSource getTargetDataSource() {
            return readers != null
                            && TransactionSynchronizationManager.isCurrentTransactionReadOnly()
                    ? readers
                    : super.getTargetDataSource();
        }

        @Override
        public void close() {
            if (readers != null) readers.close();
            writer.close();
        }
    }
}
