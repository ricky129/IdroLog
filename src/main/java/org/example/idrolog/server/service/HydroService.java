package org.example.idrolog.server.service;

import java.util.List;
import org.example.idrolog.server.model.RainResponse;
import org.example.idrolog.server.model.RiverResponse;
import org.example.idrolog.server.model.WeatherSnapshot;
import org.example.idrolog.server.db.DatabaseManager;
import org.example.idrolog.server.db.SnapshotsRepository;
import org.example.idrolog.server.processing.DataProcessor;
import org.springframework.stereotype.Service;

@Service
public class HydroService {

    private final SnapshotsRepository repository;

    public HydroService(SnapshotsRepository repository) {
        this.repository = repository;
    }

    public RiverResponse getRiver(int hours) {
        List<WeatherSnapshot> snapshots = repository
                .getLastHours(hours, DatabaseManager.TABLE_RIVER);
        return new RiverResponse(
                snapshots,
                DataProcessor.alertFor(snapshots),
                DataProcessor.trendOf(snapshots)
        );
    }

    public RainResponse getRain(int hours) {
        List<WeatherSnapshot> snapshots = repository
                .getLastHours(hours, DatabaseManager.TABLE_PRECIPITATION);
        return new RainResponse(
                snapshots,
                DataProcessor.totalRain(snapshots)
        );
    }
}
