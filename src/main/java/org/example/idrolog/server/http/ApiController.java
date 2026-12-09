package org.example.idrolog.server.http;

import org.example.idrolog.server.model.RainResponse;
import org.example.idrolog.server.model.RiverResponse;
import org.example.idrolog.server.service.HydroService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ApiController {

    private final HydroService hydroService;

    public ApiController(HydroService hydroService) {
        this.hydroService = hydroService;
    }

    @GetMapping("/health")
    public String health() {
        return "OK";
    }

    @GetMapping("/river_levels")
    public RiverResponse riverLevels(@RequestParam(defaultValue = "24") int hours) {
        return hydroService.getRiver(hours);
    }

    @GetMapping("/precipitation")
    public RainResponse precipitation(@RequestParam(defaultValue = "24") int hours) {
        return hydroService.getRain(hours);
    }
}
