package com.example.kafka.proxy;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * KAFKABRK-2: the resolved runtime classpath must not contain the vulnerable dependency versions.
 * Each entry names a class from the jar and the minimum version that fixes the advisories.
 */
class VulnerableDependencyVersionsTest {

    private static final String[][] MINIMUMS = {
        {"org.apache.kafka.clients.producer.KafkaProducer", "kafka-clients", "3.9.2"},
        {"com.fasterxml.jackson.databind.ObjectMapper", "jackson-databind", "2.18.11"},
        {"com.fasterxml.jackson.core.JsonFactory", "jackson-core", "2.18.11"},
        {"org.xerial.snappy.Snappy", "snappy-java", "1.1.10.9"},
        {"net.jpountz.lz4.LZ4Factory", "lz4-java", "1.8.1"},
        {"org.eclipse.jetty.server.Server", "jetty-server", "9.4.57"},
        {"org.eclipse.jetty.http.HttpParser", "jetty-http", "9.4.58"},
        {"org.eclipse.jetty.security.SecurityHandler", "jetty-security", "9.4.58"},
        {"org.eclipse.jetty.xml.XmlParser", "jetty-xml", "9.4.52"},
        {"ch.qos.logback.core.Context", "logback-core", "1.5.34"},
    };

    @Test
    void resolvedDependenciesAreAtFixedVersions() throws Exception {
        List<String> problems = new ArrayList<>();
        for (String[] m : MINIMUMS) {
            String jar = new File(Class.forName(m[0], false, getClass().getClassLoader())
                    .getProtectionDomain().getCodeSource().getLocation().toURI()).getName();
            Matcher v = Pattern.compile("^" + Pattern.quote(m[1]) + "-(\\d+(?:\\.\\d+)*)").matcher(jar);
            if (!v.find()) {
                problems.add(m[1] + ": cannot parse version from " + jar);
            } else if (compare(v.group(1), m[2]) < 0) {
                problems.add(m[1] + " " + v.group(1) + " < required " + m[2]);
            }
        }
        assertTrue(problems.isEmpty(), "Vulnerable dependency versions on classpath: " + problems);
    }

    private static int compare(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? Integer.parseInt(x[i]) : 0;
            int q = i < y.length ? Integer.parseInt(y[i]) : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }
}
