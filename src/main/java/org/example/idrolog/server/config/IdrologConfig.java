package org.example.idrolog.server.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.sql.DataSource;
import org.example.idrolog.server.api.ApiOneClient;
import org.example.idrolog.server.api.ApiTwoClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

@Configuration
public class IdrologConfig {

    @Bean
    public ApiOneClient apiOneClient(@Value("${station.id:#{null}}") String stationId) {
        if (stationId == null || stationId.isBlank())
            throw new IllegalStateException("station.id mancante in config.properties");
        return new ApiOneClient(stationId);
    }

    @Bean
    public ApiTwoClient apiTwoClient(
            @Value("${station.latitude:#{null}}") Double latitude,
            @Value("${station.longitude:#{null}}") Double longitude) {
        if (latitude == null || longitude == null)
            throw new IllegalStateException("coordinate mancanti in config.properties");
        return new ApiTwoClient(latitude, longitude);
    }

    @Bean
    public DataSource dataSource(@Value("${idrolog.db.path}") String dbPath) throws IOException {
        Path parent = Path.of(dbPath).getParent();
        if (parent != null)
            Files.createDirectories(parent);
        SQLiteConfig config = new SQLiteConfig();
        config.setJournalMode(SQLiteConfig.JournalMode.WAL);
        config.setTempStore(SQLiteConfig.TempStore.MEMORY);
        config.setBusyTimeout(5000);

        SQLiteDataSource dataSource = new SQLiteDataSource(config);
        dataSource.setUrl("jdbc:sqlite:" + dbPath);
        return dataSource;
    }
}
