package org.lhy.iotplatform.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import java.time.Duration;

@SpringBootTest
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    protected static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.0"))
            .withDatabaseName("iot_platform")
            .withUsername("test")
            .withPassword("test")
            .withEnv("TZ", "Asia/Shanghai")
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("db/schema.sql"),
                    "/docker-entrypoint-initdb.d/01_schema.sql")
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("db/02_device_task.sql"),
                    "/docker-entrypoint-initdb.d/02_device_task.sql")
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("db/03_security.sql"),
                    "/docker-entrypoint-initdb.d/03_security.sql")
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("db/04_device_status.sql"),
                    "/docker-entrypoint-initdb.d/04_device_status.sql")
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("db/05_command.sql"),
                    "/docker-entrypoint-initdb.d/05_command.sql")
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("db/06_contract.sql"),
                    "/docker-entrypoint-initdb.d/06_contract.sql")
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("db/07_dedup_event_time.sql"),
                    "/docker-entrypoint-initdb.d/07_dedup_event_time.sql")
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("db/08_device_status_history.sql"),
                    "/docker-entrypoint-initdb.d/08_device_status_history.sql")
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("db/09_dead_letter.sql"),
                    "/docker-entrypoint-initdb.d/09_dead_letter.sql");

    protected static final GenericContainer<?> EMQX = new GenericContainer<>(DockerImageName.parse("emqx/emqx:6.3.3"))
            .withExposedPorts(1883)
            .waitingFor(Wait.forListeningPorts(1883))
            .withStartupTimeout(Duration.ofSeconds(90));

    protected static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7"))
            .withExposedPorts(6379)
            .waitingFor(Wait.forListeningPort())
            .withStartupTimeout(Duration.ofSeconds(60));

    static {
        MYSQL.start();
        EMQX.start();
        REDIS.start();
    }

    @DynamicPropertySource
    static void registerContainerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:mysql://" + MYSQL.getHost() + ":" + MYSQL.getMappedPort(3306)
                + "/iot_platform?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&rewriteBatchedStatements=true");
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("iot.mqtt.broker-url", () -> "tcp://" + EMQX.getHost() + ":" + EMQX.getMappedPort(1883));
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }
}
