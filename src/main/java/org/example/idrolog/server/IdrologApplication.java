package org.example.idrolog.server;

import com.vaadin.flow.component.page.AppShellConfigurator;
import com.vaadin.flow.component.page.Push;
import com.vaadin.flow.server.PWA;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@PWA(name = "IdroLog", shortName = "IdroLog", description = "Monitoraggio livello idrometrico e precipitazioni")
@Push
public class IdrologApplication implements AppShellConfigurator {

    public static void main(String[] args) {
        SpringApplication.run(IdrologApplication.class, args);
    }
}
