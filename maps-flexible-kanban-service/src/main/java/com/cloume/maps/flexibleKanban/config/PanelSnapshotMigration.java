package com.cloume.maps.flexibleKanban.config;

import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Hibernate update treats legacy varchar and text as compatible on existing installations. */
@Component
@Profile({"postgres", "mysql"})
@ConditionalOnProperty(name = "spring.jpa.hibernate.ddl-auto", havingValue = "update")
public class PanelSnapshotMigration implements ApplicationRunner {
    private final JdbcTemplate jdbc;

    public PanelSnapshotMigration(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean mysql = jdbc.execute((ConnectionCallback<Boolean>) connection ->
                "MySQL".equals(connection.getMetaData().getDatabaseProductName()));
        String schema = mysql ? "database()" : "current_schema()";
        widen(mysql, schema, "panel_for_page_client", List.of("component_ids", "styles_string"));
        widen(mysql, schema, "page_route", List.of("data_string"));
        widen(mysql, schema, "page_route_client", List.of("data_string"));
    }

    private void widen(boolean mysql, String schema, String table, List<String> columns) {
        List<String> legacy = jdbc.queryForList(
                """
                select column_name from information_schema.columns
                where table_name = ?
                  and data_type in ('varchar', 'character varying')
                  and character_maximum_length = 255
                  and table_schema = %s
                """.formatted(schema),
                String.class, table);
        for (String column : columns) {
            if (legacy.contains(column)) {
                String change = mysql ? "modify column " + column + " text"
                        : "alter column " + column + " type text";
                jdbc.execute("alter table " + table + " " + change);
            }
        }
    }
}
