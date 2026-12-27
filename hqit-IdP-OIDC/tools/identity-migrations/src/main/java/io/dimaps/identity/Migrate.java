package io.dimaps.identity;
import org.flywaydb.core.Flyway;
/** Dedicated migration job; only connects to the identity service's own database. */
public class Migrate {
    public static void main(String[] args) {
        Flyway.configure().dataSource(System.getenv("DB_URL"),System.getenv("DB_USER"),System.getenv("DB_PASSWORD"))
            .locations("classpath:db/migration").cleanDisabled(true).validateMigrationNaming(true).load().migrate();
    }
}
