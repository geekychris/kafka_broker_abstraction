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
            // Explicit dummy token: the service really starts, so the tests below cannot pass
            // vacuously (KAFKABRK-3) and do not depend on ambient env.
            service = new BrokerDiscoveryService(PORT, "dummy-test-token");
            service.start();
            Thread.sleep(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void authenticatedTopicListIsAllowed() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create("http://localhost:" + PORT + "/api/topics"))
            .header("Authorization", "Bearer dummy-test-token").GET().build();
        assertEquals(200, HTTP.send(req, HttpResponse.BodyHandlers.ofString()).statusCode());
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
        assertNotNull(service);
        int status = send("GET", "/api/topics").statusCode();
        assertTrue(status == 401 || status == 403,
            "unauthenticated GET /api/topics must be refused but returned " + status);
    }

    @Test
    void unauthenticatedAdminDeleteIsRefused() throws Exception {
        assertNotNull(service);
        int status = send("DELETE", "/api/admin/topics").statusCode();
        assertTrue(status == 401 || status == 403,
            "unauthenticated DELETE /api/admin/topics must be refused but returned " + status);
    }

    @Test
    void noWildcardCors() throws Exception {
        assertNotNull(service);
        HttpResponse<String> r = send("GET", "/api/topics");
        assertNotEquals("*", r.headers().firstValue("Access-Control-Allow-Origin").orElse(null),
            "Access-Control-Allow-Origin must not be *");
    }
}
