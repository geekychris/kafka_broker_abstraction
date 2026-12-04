package com.example.kafka.discovery.common;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonProperty.Access;
import java.util.List;
import java.util.Map;

/**
 * Represents metadata for a Kafka topic including broker information and security configuration.
 */
public record TopicMetadata(
    String topicName,
    List<BrokerInfo> brokers,
    SecurityConfig securityConfig,
    Map<String, String> additionalProperties
) {
    
    /**
     * Represents information about a Kafka broker.
     */
    public record BrokerInfo(
        int id,
        String host,
        int port,
        boolean isController
    ) {}
    
    /**
     * Represents security configuration for connecting to a topic.
     * Password fields are write-only: they are never serialized into discovery responses;
     * clients must obtain them from their own secret store.
     */
    public record SecurityConfig(
        SecurityProtocol protocol,
        String keystorePath,
        @JsonProperty(access = Access.WRITE_ONLY) String keystorePassword,
        String truststorePath,
        @JsonProperty(access = Access.WRITE_ONLY) String truststorePassword,
        String saslMechanism,
        String saslUsername,
        @JsonProperty(access = Access.WRITE_ONLY) String saslPassword,
        Map<String, String> additionalSecurityProps
    ) {
        
        public enum SecurityProtocol {
            PLAINTEXT,
            SSL,
            SASL_PLAINTEXT,
            SASL_SSL
        }
        
        /**
         * Creates a basic PLAINTEXT security configuration.
         */
        public static SecurityConfig plaintext() {
            return new SecurityConfig(
                SecurityProtocol.PLAINTEXT,
                null, null, null, null,
                null, null, null,
                Map.of()
            );
        }
        
        /**
         * Creates an SSL configuration with mutual authentication.
         */
        public static SecurityConfig ssl(String keystorePath, String keystorePassword,
                                       String truststorePath, String truststorePassword) {
            return new SecurityConfig(
                SecurityProtocol.SSL,
                keystorePath, keystorePassword,
                truststorePath, truststorePassword,
                null, null, null,
                Map.of()
            );
        }
    }
}
