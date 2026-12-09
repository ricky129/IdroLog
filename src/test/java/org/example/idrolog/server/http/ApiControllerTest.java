package org.example.idrolog.server.http;

import org.example.idrolog.server.model.AlertLevel;
import org.example.idrolog.server.model.RainResponse;
import org.example.idrolog.server.model.RiverResponse;
import org.example.idrolog.server.model.WeatherSnapshot;
import org.example.idrolog.server.config.IdrologConfig;
import org.example.idrolog.server.db.DatabaseManager;
import org.example.idrolog.server.db.SnapshotsRepository;
import org.example.idrolog.server.service.HydroService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ApiControllerTest {

    @Test
    void endpointsReturnHealthAndDelegatedResponses(@TempDir Path tempDir) throws Exception {
        DataSource dataSource = new IdrologConfig().dataSource(tempDir.resolve("api.db").toString());
        JdbcClient jdbcClient = JdbcClient.create(dataSource);
        new DatabaseManager(jdbcClient).initSchema();
        SnapshotsRepository repository = new SnapshotsRepository(jdbcClient);
        HydroService hydroService = new HydroService(repository);
        ApiController controller = new ApiController(hydroService);

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        repository.save(new WeatherSnapshot(3.2, now.minus(10, ChronoUnit.MINUTES)), DatabaseManager.TABLE_RIVER);
        repository.save(new WeatherSnapshot(4.5, now.minus(10, ChronoUnit.MINUTES)), DatabaseManager.TABLE_PRECIPITATION);

        assertEquals("OK", controller.health());

        RiverResponse river = controller.riverLevels(6);
        assertEquals(1, river.snapshots().size());
        assertEquals(AlertLevel.RED, river.alert());

        RainResponse rain = controller.precipitation(6);
        assertEquals(1, rain.snapshots().size());
        assertEquals(4.5, rain.total(), 1e-9);
    }
}
