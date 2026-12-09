package org.example.idrolog.server.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IdrologConfigTest {

    private final IdrologConfig config = new IdrologConfig();

    @Test
    void apiOneClientValidatesStationId() {
        assertNotNull(config.apiOneClient("12345"));
        assertThrows(IllegalStateException.class, () -> config.apiOneClient(null));
        assertThrows(IllegalStateException.class, () -> config.apiOneClient("   "));
    }

    @Test
    void apiTwoClientValidatesCoordinates() {
        assertNotNull(config.apiTwoClient(44.49, 11.34));
        assertThrows(IllegalStateException.class, () -> config.apiTwoClient(null, 11.34));
        assertThrows(IllegalStateException.class, () -> config.apiTwoClient(44.49, null));
    }

    @Test
    void dataSourceCreatesParentDirectoryAndConnects(@TempDir Path tempDir) throws Exception {
        Path dbFile = tempDir.resolve("nested/idrolog.db");
        DataSource ds = config.dataSource(dbFile.toString());

        assertTrue(Files.isDirectory(dbFile.getParent()));
        try (var conn = ds.getConnection()) {
            assertNotNull(conn);
        }
    }
}
