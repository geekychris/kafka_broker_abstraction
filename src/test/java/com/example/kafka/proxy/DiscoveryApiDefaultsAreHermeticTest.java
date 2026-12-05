package com.example.kafka.proxy;

import com.example.kafka.discovery.server.BrokerDiscoveryService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * KAFKABRK-3: the suite must give the same verdict regardless of the machine's environment.
 * A service built with no token must refuse to start; that is what KAFKABRK-1 specified. Unlike
 * DiscoveryApiUnauthenticatedAccessTest this has no "return early if it did not start" escape
 * hatch, so it cannot pass vacuously. It fails when DISCOVERY_INSECURE_DEV=true leaks in from
 * the environment (e.g. a CI agent or developer shell), which the suite does not isolate against.
 */
public class DiscoveryApiDefaultsAreHermeticTest {
    @Test
    void noTokenMeansStartIsRefused() {
        BrokerDiscoveryService svc = new BrokerDiscoveryService(9881, null);
        try {
            assertThrows(IllegalStateException.class, svc::start,
                "start() without a token must be refused; ambient DISCOVERY_INSECURE_DEV="
                    + System.getenv("DISCOVERY_INSECURE_DEV") + " must not leak into the test run");
        } finally {
            svc.stop();
        }
    }
}
