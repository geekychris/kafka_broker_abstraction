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

/** KAFKABRK-1: responses never carry passwords; a token is required. */
public class DiscoveryApiSecretsTest {
    private static final int PORT = 9878;
    private static final String TOKEN = "secret-token";
    private static BrokerDiscoveryService service;
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @BeforeAll
    static void start() {
        service = new BrokerDiscoveryService(PORT, TOKEN);
        service.start();
    }

    @AfterAll
    static void stop() { service.stop(); }

    private static HttpResponse<String> call(String method, String path, String token, String body) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + PORT + path))
            .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (token != null) b.header("Authorization", "Bearer " + token);
        return HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void wrongOrMissingTokenRefused() throws Exception {
        assertEquals(401, call("GET", "/api/topics", null, null).statusCode());
        assertEquals(401, call("GET", "/api/topics", "nope", null).statusCode());
        assertEquals(200, call("GET", "/health", null, null).statusCode());
    }

    @Test
    void responsesContainNoPasswordFields() throws Exception {
        String body = "{\"topicName\":\"t1\",\"brokers\":[],\"securityConfig\":{\"protocol\":\"SASL_SSL\","
            + "\"keystorePath\":\"/k\",\"keystorePassword\":\"KSPW\",\"truststorePath\":\"/t\","
            + "\"truststorePassword\":\"TSPW\",\"saslMechanism\":\"PLAIN\",\"saslUsername\":\"u\","
            + "\"saslPassword\":\"SASLPW\",\"additionalSecurityProps\":{}},\"additionalProperties\":{}}";
        assertEquals(201, call("POST", "/api/topics", TOKEN, body).statusCode());
        for (String path : new String[]{"/api/topics/t1", "/api/topics/prod-topic", "/api/admin/topics"}) {
            HttpResponse<String> r = call("GET", path, TOKEN, null);
            assertEquals(200, r.statusCode());
            assertFalse(r.body().toLowerCase().contains("password"), path + " leaked: " + r.body());
            assertFalse(r.body().contains("KSPW") || r.body().contains("SASLPW") || r.body().contains("TSPW"));
        }
        assertNull(call("GET", "/api/topics", TOKEN, null).headers().firstValue("Access-Control-Allow-Origin").orElse(null));
    }

    @Test
    void startRefusedWithoutTokenUnlessDevOptIn() {
        assertThrows(IllegalStateException.class, () -> new BrokerDiscoveryService(9879, null).start());
    }
}
