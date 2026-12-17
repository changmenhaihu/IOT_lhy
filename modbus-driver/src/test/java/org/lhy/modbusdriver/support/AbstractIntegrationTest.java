package org.lhy.modbusdriver.support;

import com.sun.net.httpserver.HttpServer;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

@SpringBootTest
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    private static final String EMPTY_CONFIG_SNAPSHOT =
            "{\"version\":\"test-empty\",\"generatedAt\":\"2026-12-16T00:00:00Z\",\"devices\":[]}";

    protected static final GenericContainer<?> EMQX = new GenericContainer<>(DockerImageName.parse("emqx/emqx:6.3.3"))
            .withExposedPorts(1883)
            .waitingFor(Wait.forListeningPorts(1883))
            .withStartupTimeout(Duration.ofSeconds(90));

    protected static final AtomicInteger CONFIG_REQUEST_COUNT = new AtomicInteger();
    protected static final int CONFIG_STUB_PORT;

    private static final HttpServer CONFIG_STUB;

    static {
        EMQX.start();
        try {
            CONFIG_STUB = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            byte[] body = EMPTY_CONFIG_SNAPSHOT.getBytes(StandardCharsets.UTF_8);
            CONFIG_STUB.createContext("/api/collector/config", exchange -> {
                CONFIG_REQUEST_COUNT.incrementAndGet();
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            });
            CONFIG_STUB.start();
            CONFIG_STUB_PORT = CONFIG_STUB.getAddress().getPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void registerContainerProperties(DynamicPropertyRegistry registry) {
        registry.add("iot.mqtt.broker-url", () -> "tcp://" + EMQX.getHost() + ":" + EMQX.getMappedPort(1883));
        registry.add("iot.collector.config-url", () -> "http://127.0.0.1:" + CONFIG_STUB_PORT + "/api/collector/config");
    }
}
