package org.example.idrolog.server.db;

import java.time.Instant;
import java.util.List;
import org.example.idrolog.server.model.WeatherSnapshot;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class SnapshotsRepository {

    private final JdbcClient jdbcClient;

    public SnapshotsRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public void save(WeatherSnapshot snapshot, String table) {
        validateTable(table);

        jdbcClient.sql("INSERT OR IGNORE INTO " + table + " (value, timestamp) VALUES (?, ?)")
                .param(snapshot.value())
                .param(snapshot.timestamp().toString())
                .update();

    }

    public List<WeatherSnapshot> getLastHours(int hours, String table) {
        validateTable(table);

        return jdbcClient.sql("""
                SELECT value, timestamp
                FROM %s
                WHERE timestamp >= strftime('%%Y-%%m-%%dT%%H:%%M:%%SZ', datetime('now', ?))
                ORDER BY timestamp ASC
                """.formatted(table))
                .param("-" + hours + " hours")
                .query((rs, rowNum) -> new WeatherSnapshot(
                rs.getDouble("value"),
                Instant.parse(rs.getString("timestamp"))
        )).list();

    }

    private void validateTable(String table) {
        if (!DatabaseManager.TABLE_RIVER.equals(table)
                && !DatabaseManager.TABLE_PRECIPITATION.equals(table)) {
            throw new IllegalArgumentException("Invalid table name: " + table);
        }
    }
}
