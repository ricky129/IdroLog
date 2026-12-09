package org.example.idrolog.server.service;

import com.vaadin.flow.shared.Registration;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class DataUpdateBroadcaster {

    private final Set<Runnable> listeners = ConcurrentHashMap.newKeySet();

    public Registration register(Runnable listener) {
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    public void broadcast() {
        for (Runnable listener : listeners) {
            try {
                listener.run();
            } catch (Exception ignored) {
                // evita che una sessione/tab già chiusa blocchi la notifica alle altre
            }
        }
    }
}
