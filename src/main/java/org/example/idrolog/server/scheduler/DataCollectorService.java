package org.example.idrolog.server.scheduler;

import java.util.concurrent.TimeUnit;
import org.example.idrolog.server.api.ApiOneClient;
import org.example.idrolog.server.api.ApiTwoClient;
import org.example.idrolog.server.db.DatabaseManager;
import org.example.idrolog.server.db.SnapshotsRepository;
import org.example.idrolog.server.service.DataUpdateBroadcaster;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class DataCollectorService {

    private final ApiOneClient apiOneClient;
    private final ApiTwoClient apiTwoClient;
    private final SnapshotsRepository repository;
    private final DataUpdateBroadcaster broadcaster;

    public DataCollectorService(ApiOneClient apiOneClient, ApiTwoClient apiTwoClient, SnapshotsRepository repository, DataUpdateBroadcaster broadcaster) {
        this.apiOneClient = apiOneClient;
        this.apiTwoClient = apiTwoClient;
        this.repository = repository;
        this.broadcaster = broadcaster;
    }

    @Scheduled(fixedRate = 15, timeUnit = TimeUnit.MINUTES)
    public void collectOne() {
        try {
            var snapshot = apiOneClient.fetchHydro();
            if (snapshot != null) {
                repository.save(snapshot, DatabaseManager.TABLE_RIVER);
                broadcaster.broadcast();
            }
        } catch (Exception e) {
            System.err.println("Errore durante la raccolta: " + e.getMessage());
            e.printStackTrace();
        }
    }

    @Scheduled(fixedRate = 60, timeUnit = TimeUnit.MINUTES)
    public void collectTwo() {
        try {
            var snapshots = apiTwoClient.fetchRain();
            if (snapshots != null && !snapshots.isEmpty()) {
                for (var snapshot : snapshots) {
                    repository.save(snapshot, DatabaseManager.TABLE_PRECIPITATION);
                }
                broadcaster.broadcast();
            }
        } catch (Exception e) {
            System.err.println("Errore durante la raccolta: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
