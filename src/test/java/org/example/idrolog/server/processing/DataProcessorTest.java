package org.example.idrolog.server.processing;

import org.example.idrolog.server.model.AlertLevel;
import org.example.idrolog.server.model.Trend;
import org.example.idrolog.server.model.WeatherSnapshot;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DataProcessorTest {

    @Test
    void alertForHandlesEmptyAndThresholds() {
        Instant t1 = Instant.parse("2026-01-01T10:00:00Z");
        Instant t2 = Instant.parse("2026-01-01T10:15:00Z");

        assertEquals(AlertLevel.NORMAL, DataProcessor.alertFor(List.of()));
        assertEquals(AlertLevel.NORMAL, DataProcessor.alertFor(List.of(new WeatherSnapshot(1.99, t1))));
        assertEquals(AlertLevel.ORANGE, DataProcessor.alertFor(List.of(
                new WeatherSnapshot(1.0, t1),
                new WeatherSnapshot(2.0, t2)
        )));
        assertEquals(AlertLevel.RED, DataProcessor.alertFor(List.of(
                new WeatherSnapshot(2.5, t1),
                new WeatherSnapshot(3.0, t2)
        )));
    }

    @Test
    void trendOfDetectsRisingFallingAndSteady() {
        Instant t1 = Instant.parse("2026-01-01T10:00:00Z");
        Instant t2 = Instant.parse("2026-01-01T10:15:00Z");

        assertEquals(Trend.STEADY, DataProcessor.trendOf(List.of()));
        assertEquals(Trend.STEADY, DataProcessor.trendOf(List.of(new WeatherSnapshot(1.0, t1))));
        assertEquals(Trend.RISING, DataProcessor.trendOf(List.of(
                new WeatherSnapshot(1.00, t1),
                new WeatherSnapshot(1.05, t2)
        )));
        assertEquals(Trend.FALLING, DataProcessor.trendOf(List.of(
                new WeatherSnapshot(1.05, t1),
                new WeatherSnapshot(1.00, t2)
        )));
        assertEquals(Trend.STEADY, DataProcessor.trendOf(List.of(
                new WeatherSnapshot(1.00, t1),
                new WeatherSnapshot(1.01, t2)
        )));
    }

    @Test
    void totalRainSumsSnapshots() {
        Instant t1 = Instant.parse("2026-01-01T10:00:00Z");
        Instant t2 = Instant.parse("2026-01-01T11:00:00Z");

        assertEquals(0.0, DataProcessor.totalRain(List.of()), 1e-9);
        assertEquals(3.7, DataProcessor.totalRain(List.of(
                new WeatherSnapshot(1.2, t1),
                new WeatherSnapshot(2.5, t2)
        )), 1e-9);
    }
}
