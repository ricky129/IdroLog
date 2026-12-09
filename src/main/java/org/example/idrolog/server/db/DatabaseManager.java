package org.example.idrolog.server.db;

import jakarta.annotation.PostConstruct;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component

public class DatabaseManager {

    public static final String TABLE_RIVER = "river_levels";
    public static final String TABLE_PRECIPITATION = "precipitation";

    private final JdbcClient jdbcClient;

    public DatabaseManager(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @PostConstruct
    public void initSchema() {
        jdbcClient.sql("""
        CREATE TABLE IF NOT EXISTS river_levels (
            id        INTEGER PRIMARY KEY AUTOINCREMENT,
            value     REAL    NOT NULL,
            timestamp TEXT    NOT NULL UNIQUE
        )
    """).update();
        jdbcClient.sql("""
        CREATE TABLE IF NOT EXISTS precipitation (
            id        INTEGER PRIMARY KEY AUTOINCREMENT,
            value     REAL    NOT NULL,
            timestamp TEXT    NOT NULL UNIQUE
        )
    """).update();
    }

}
