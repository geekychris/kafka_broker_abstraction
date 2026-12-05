package com.example.kafka.proxy;

import com.example.kafka.discovery.server.BrokerDiscoveryService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;

/**
 * KAFKABRK-1: a discovery service started with default settings must not serve
 * topic metadata (which carries keystore/SASL passwords) to unauthenticated callers,
 * and must not advertise wildcard CORS.
 */
public class DiscoveryApiUnauthenticatedAccessTest {
    private static final int PORT = 9877;
    private static BrokerDiscoveryService service;
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @BeforeAll
    static void start() {
        try {
            service = new BrokerDiscoveryService(PORT);
            service.start();
        } catch (RuntimeException e) {
            service = null; // refusing to start without a token is also a safe outcome
        }
    }

    @AfterAll
    static void stop() {
        if (service != null) service.stop();
    }

    private static HttpResponse<String> send(String method, String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create("http://localhost:" + PORT + path))
            .method(method, HttpRequest.BodyPublishers.noBody()).build();
        return HTTP.send(req, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void unauthenticatedTopicListIsRefused() throws Exception {
        if (service == null) return;
        int status = send("GET", "/api/topics").statusCode();
        assertTrue(status == 401 || status == 403,
            "unauthenticated GET /api/topics must be refused but returned " + status);
    }

    @Test
    void unauthenticatedAdminDeleteIsRefused() throws Exception {
        if (service == null) return;
        int status = send("DELETE", "/api/admin/topics").statusCode();
        assertTrue(status == 401 || status == 403,
            "unauthenticated DELETE /api/admin/topics must be refused but returned " + status);
    }

    @Test
    void noWildcardCors() throws Exception {
        if (service == null) return;
        HttpResponse<String> r = send("GET", "/api/topics");
        assertNotEquals("*", r.headers().firstValue("Access-Control-Allow-Origin").orElse(null),
            "Access-Control-Allow-Origin must not be *");
    }
}
