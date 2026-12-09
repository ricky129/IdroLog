package org.example.idrolog.server.service;

import org.example.idrolog.server.model.AlertLevel;
import org.example.idrolog.server.model.RainResponse;
import org.example.idrolog.server.model.RiverResponse;
import org.example.idrolog.server.model.Trend;
import org.example.idrolog.server.model.WeatherSnapshot;
import org.example.idrolog.server.config.IdrologConfig;
import org.example.idrolog.server.db.DatabaseManager;
import org.example.idrolog.server.db.SnapshotsRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HydroServiceTest {

    @TempDir
    Path tempDir;

    private SnapshotsRepository repository;
    private HydroService hydroService;

    @BeforeEach
    void setUp() throws Exception {
        DataSource dataSource = new IdrologConfig().dataSource(tempDir.resolve("test.db").toString());
        JdbcClient jdbcClient = JdbcClient.create(dataSource);
        new DatabaseManager(jdbcClient).initSchema();
        repository = new SnapshotsRepository(jdbcClient);
        hydroService = new HydroService(repository);
    }

    @Test
    void getRiverFiltersByWindowDeduplicatesAndComputesAlertAndTrend() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant oldTimestamp = now.minus(10, ChronoUnit.HOURS);
        Instant t1 = now.minus(30, ChronoUnit.MINUTES);
        Instant t2 = now.minus(15, ChronoUnit.MINUTES);

        repository.save(new WeatherSnapshot(0.5, oldTimestamp), DatabaseManager.TABLE_RIVER);
        repository.save(new WeatherSnapshot(1.8, t1), DatabaseManager.TABLE_RIVER);
        repository.save(new WeatherSnapshot(2.3, t2), DatabaseManager.TABLE_RIVER);
        // duplicate timestamp should be ignored
        repository.save(new WeatherSnapshot(9.9, t2), DatabaseManager.TABLE_RIVER);

        RiverResponse response = hydroService.getRiver(6);

        assertEquals(2, response.snapshots().size());
        assertEquals(1.8, response.snapshots().get(0).value(), 1e-9);
        assertEquals(2.3, response.snapshots().get(1).value(), 1e-9);
        assertEquals(AlertLevel.ORANGE, response.alert());
        assertEquals(Trend.RISING, response.trend());
    }

    @Test
    void getRainComputesTotalAndHandlesEmptyDatabase() {
        RainResponse empty = hydroService.getRain(6);
        assertTrue(empty.snapshots().isEmpty());
        assertEquals(0.0, empty.total(), 1e-9);

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        repository.save(new WeatherSnapshot(1.5, now.minus(2, ChronoUnit.HOURS)), DatabaseManager.TABLE_PRECIPITATION);
        repository.save(new WeatherSnapshot(2.2, now.minus(1, ChronoUnit.HOURS)), DatabaseManager.TABLE_PRECIPITATION);

        RainResponse response = hydroService.getRain(6);
        assertEquals(2, response.snapshots().size());
        assertEquals(3.7, response.total(), 1e-9);
    }
}
