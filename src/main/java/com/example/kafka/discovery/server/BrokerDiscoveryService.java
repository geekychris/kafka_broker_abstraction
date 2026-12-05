package com.example.kafka.discovery.server;

import com.example.kafka.discovery.common.TopicMetadata;
import com.fasterxml.jackson.databind.ObjectMapper;
import spark.Request;
import spark.Response;

import static spark.Spark.*;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.Set;

/**
 * REST API service for broker discovery that provides topic metadata endpoints.
 */
public class BrokerDiscoveryService {
    
    private static final Logger logger = LoggerFactory.getLogger(BrokerDiscoveryService.class);
    
    private final TopicMetadataStore metadataStore;
    private final ObjectMapper objectMapper;
    private final int port;
    private final String apiToken;
    private boolean running = false;

    /** System property / env var holding the API token. */
    public static final String TOKEN_PROPERTY = "discovery.api.token";
    public static final String TOKEN_ENV = "DISCOVERY_API_TOKEN";
    /** Explicit local-dev opt-in (off by default) that disables authentication. */
    public static final String INSECURE_PROPERTY = "discovery.insecure.dev";
    public static final String INSECURE_ENV = "DISCOVERY_INSECURE_DEV";

    /**
     * Creates a service whose API token is read from the {@code discovery.api.token}
     * system property or {@code DISCOVERY_API_TOKEN} env var. If none is set, {@link #start()}
     * refuses to start unless local-dev insecure mode is explicitly enabled.
     */
    public BrokerDiscoveryService(int port) {
        this(port, configured(TOKEN_PROPERTY, TOKEN_ENV));
    }

    /**
     * @param apiToken bearer token required on all endpoints except /health; null/blank means
     *                 "not configured" (start fails unless insecure dev mode is opted into)
     */
    public BrokerDiscoveryService(int port, String apiToken) {
        this.apiToken = (apiToken == null || apiToken.isBlank()) ? null : apiToken;
        this.port = port;
        this.metadataStore = new TopicMetadataStore();
        this.objectMapper = new ObjectMapper();
    }
    
    private static String configured(String prop, String env) {
        String v = System.getProperty(prop);
        return v != null ? v : System.getenv(env);
    }

    private static boolean insecureDevEnabled() {
        String v = configured(INSECURE_PROPERTY, INSECURE_ENV);
        return "true".equalsIgnoreCase(v);
    }

    private boolean tokenMatches(String header) {
        if (header == null || !header.startsWith("Bearer ")) return false;
        byte[] given = header.substring(7).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] expected = apiToken.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return java.security.MessageDigest.isEqual(given, expected);
    }

    /**
     * Starts the broker discovery service.
     */
    public void start() {
        if (running) {
            throw new IllegalStateException("Service is already running");
        }
        
        final boolean authEnabled = apiToken != null;
        if (!authEnabled) {
            if (!insecureDevEnabled()) {
                throw new IllegalStateException("No API token configured: set " + TOKEN_ENV + " (or -D"
                    + TOKEN_PROPERTY + ") or, for local development only, " + INSECURE_ENV + "=true");
            }
            logger.warn("INSECURE DEV MODE: discovery API authentication is disabled");
        }

        port(port);

        // No CORS headers are emitted: cross-origin browser access is not supported.
        before((request, response) -> {
            response.type("application/json");
            if (authEnabled && !"/health".equals(request.pathInfo())
                    && !tokenMatches(request.headers("Authorization"))) {
                response.header("WWW-Authenticate", "Bearer");
                halt(401, json(Map.of("error", "Unauthorized")));
            }
        });
        
        // Health check endpoint
        get("/health", this::healthCheck);
        
        // Topic metadata endpoints
        get("/api/topics", this::listTopics);
        get("/api/topics/:name", this::getTopicMetadata);
        post("/api/topics", this::createTopicMetadata);
        put("/api/topics/:name", this::updateTopicMetadata);
        delete("/api/topics/:name", this::deleteTopicMetadata);
        post("/api/topics/:name/refresh", this::refreshTopicMetadata);
        
        // Admin endpoints
        get("/api/admin/topics", this::getAllTopicMetadata);
        delete("/api/admin/topics", this::clearAllTopics);
        get("/api/admin/stats", this::getStats);
        
        // Exception handling
        exception(Exception.class, this::handleException);
        
        // Wait for the server to start
        awaitInitialization();
        running = true;
        
        logger.info("Broker Discovery Service started on port {}", port);
    }
    
    /**
     * Stops the broker discovery service.
     */
    public void stop() {
        if (running) {
            spark.Spark.stop();
            // Spark's stop is asynchronous; wait so an immediate start() (restart, or another
            // service in the same JVM) does not fail with "must be done before route mapping".
            spark.Spark.awaitStop();
            running = false;
            logger.info("Broker Discovery Service stopped");
        }
    }
    
    /**
     * Returns whether the service is running.
     */
    public boolean isRunning() {
        return running;
    }
    
    /**
     * Gets the port the service is running on.
     */
    public int getPort() {
        return port;
    }
    
    private String healthCheck(Request req, Response res) {
        return json(Map.of("status", "healthy", "timestamp", System.currentTimeMillis()));
    }
    
    private String listTopics(Request req, Response res) {
        Set<String> topics = metadataStore.listTopics();
        return json(Map.of("topics", topics, "count", topics.size()));
    }
    
    private String getTopicMetadata(Request req, Response res) {
        String topicName = req.params(":name");
        TopicMetadata metadata = metadataStore.getTopicMetadata(topicName);
        
        if (metadata == null) {
            res.status(404);
            return json(Map.of("error", "Topic not found", "topic", topicName));
        }
        
        return json(metadata);
    }
    
    private String createTopicMetadata(Request req, Response res) {
        try {
            TopicMetadata metadata = objectMapper.readValue(req.body(), TopicMetadata.class);
            
            if (metadataStore.containsTopic(metadata.topicName())) {
                res.status(409);
                return json(Map.of("error", "Topic already exists", "topic", metadata.topicName()));
            }
            
            metadataStore.putTopicMetadata(metadata);
            res.status(201);
            return json(Map.of("message", "Topic metadata created", "topic", metadata.topicName()));
            
        } catch (Exception e) {
            res.status(400);
            return json(Map.of("error", "Invalid request body: " + e.getMessage()));
        }
    }
    
    private String updateTopicMetadata(Request req, Response res) {
        String topicName = req.params(":name");
        
        try {
            TopicMetadata metadata = objectMapper.readValue(req.body(), TopicMetadata.class);
            
            // Ensure topic name in URL matches the metadata
            if (!topicName.equals(metadata.topicName())) {
                res.status(400);
                return json(Map.of("error", "Topic name mismatch"));
            }
            
            metadataStore.putTopicMetadata(metadata);
            return json(Map.of("message", "Topic metadata updated", "topic", topicName));
            
        } catch (Exception e) {
            res.status(400);
            return json(Map.of("error", "Invalid request body: " + e.getMessage()));
        }
    }
    
    private String deleteTopicMetadata(Request req, Response res) {
        String topicName = req.params(":name");
        boolean removed = metadataStore.removeTopicMetadata(topicName);
        
        if (!removed) {
            res.status(404);
            return json(Map.of("error", "Topic not found", "topic", topicName));
        }
        
        return json(Map.of("message", "Topic metadata deleted", "topic", topicName));
    }
    
    private String refreshTopicMetadata(Request req, Response res) {
        String topicName = req.params(":name");
        
        if (!metadataStore.containsTopic(topicName)) {
            res.status(404);
            return json(Map.of("error", "Topic not found", "topic", topicName));
        }
        
        // In a real implementation, this would refresh from external sources
        logger.info("Refreshing metadata for topic: {}", topicName);
        return json(Map.of("message", "Topic metadata refreshed", "topic", topicName));
    }
    
    private String getAllTopicMetadata(Request req, Response res) {
        Map<String, TopicMetadata> allMetadata = metadataStore.getAllTopicMetadata();
        return json(Map.of("topics", allMetadata, "count", allMetadata.size()));
    }
    
    private String clearAllTopics(Request req, Response res) {
        int count = metadataStore.size();
        metadataStore.clear();
        return json(Map.of("message", "All topic metadata cleared", "deleted_count", count));
    }
    
    private String getStats(Request req, Response res) {
        return json(Map.of(
            "total_topics", metadataStore.size(),
            "service_uptime_ms", System.currentTimeMillis() - startTime,
            "port", port,
            "status", "running"
        ));
    }
    
    private void handleException(Exception e, Request req, Response res) {
        logger.error("Unhandled exception in {} {}", req.requestMethod(), req.pathInfo(), e);
        res.status(500);
        res.body(json(Map.of("error", "Internal server error", "message", e.getMessage())));
    }
    
    private String json(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            logger.error("Failed to serialize object to JSON", e);
            return "{\"error\":\"JSON serialization failed\"}";
        }
    }
    
    private static final long startTime = System.currentTimeMillis();
}
