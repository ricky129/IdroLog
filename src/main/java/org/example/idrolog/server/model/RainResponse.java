package org.example.idrolog.server.model;

import java.util.List;

/**
 *
 * @author ricky
 */
public record RainResponse(List<WeatherSnapshot> snapshots, double total) {

}
