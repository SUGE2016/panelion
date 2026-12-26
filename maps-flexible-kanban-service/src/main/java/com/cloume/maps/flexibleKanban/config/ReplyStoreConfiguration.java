package com.cloume.maps.flexibleKanban.config;

import com.cloume.maps.flexibleKanban.workflow.routing.JdbcReplyStore;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;

@Configuration(proxyBeanMethods = false)
class ReplyStoreConfiguration {
    @Bean
    JdbcReplyStore replyStore(DataSource source, PlatformTransactionManager manager) {
        // Nested permission queries must share the SQLite transaction that locks the execution.
        return source instanceof SqlitePoolConfiguration.SqlitePools
                ? new JdbcReplyStore(source, new TransactionTemplate(manager))
                : new JdbcReplyStore(source);
    }
}
