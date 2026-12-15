package com.todo.gateway.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Map;

/** Public endpoint used to demonstrate nginx round-robin load balancing across gateway instances. */
@RestController
public class PingController {

    private final String instance = resolveInstance();

    @GetMapping("/api/ping")
    public Map<String, String> ping() {
        return Map.of("status", "ok", "instance", instance);
    }

    private static String resolveInstance() {
        String fromEnv = System.getenv("INSTANCE_NAME");
        if (fromEnv != null && !fromEnv.isBlank()) {
            return fromEnv;
        }
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (UnknownHostException e) {
            return "unknown";
        }
    }
}
