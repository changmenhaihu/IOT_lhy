package org.lhy.iotplatform.deadletter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lhy.iotplatform.config.IngestProperties;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class JsonlDeadLetterStoreTest {

    @TempDir
    Path tempDir;

    // 与 Spring Boot 默认 ObjectMapper 一致：注册 JavaTimeModule，时间写为 ISO 字符串而非时间戳数组
    private final ObjectMapper objectMapper = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();

    private JsonlDeadLetterStore store(String dir) {
        IngestProperties properties = new IngestProperties();
        properties.setDeadLetterDir(dir);
        return new JsonlDeadLetterStore(objectMapper, properties);
    }

    private DeadLetterRecord record(DeadLetterErrorType errorType, int attempts) {
        return new DeadLetterRecord(
                "dev-1", "temperature", 23.5,
                LocalDateTime.of(2026, 12, 22, 10, 15, 30),
                LocalDateTime.of(2026, 12, 22, 10, 15, 31),
                OffsetDateTime.parse("2026-12-22T10:15:32+08:00"),
                errorType, "模拟入库失败", attempts);
    }

    @Test
    void writesRecordToDailyJsonlFile() throws Exception {
        String dir = tempDir.resolve("dead-letter").toString();
        store(dir).write(record(DeadLetterErrorType.DATA, 3));

        Path expected = tempDir.resolve("dead-letter")
                .resolve(java.time.LocalDate.now() + ".jsonl");
        assertThat(Files.exists(expected)).isTrue();

        List<String> lines = Files.readAllLines(expected);
        assertThat(lines).hasSize(1);

        JsonNode entry = objectMapper.readTree(lines.get(0));
        assertThat(entry.get("failedAt").asText()).isEqualTo("2026-12-22T10:15:32+08:00");
        assertThat(entry.get("errorType").asText()).isEqualTo("DATA");
        assertThat(entry.get("error").asText()).isEqualTo("模拟入库失败");
        assertThat(entry.get("attempts").asInt()).isEqualTo(3);

        JsonNode payload = entry.get("payload");
        assertThat(payload.get("deviceId").asText()).isEqualTo("dev-1");
        assertThat(payload.get("pointKey").asText()).isEqualTo("temperature");
        assertThat(payload.get("metricValue").asDouble()).isEqualTo(23.5);
        assertThat(payload.get("eventTime").asText()).isEqualTo("2026-12-22T10:15:30");
        assertThat(payload.get("receivedAt").asText()).isEqualTo("2026-12-22T10:15:31");
    }

    @Test
    void appendsRecordsInsteadOfOverwriting() throws Exception {
        String dir = tempDir.resolve("append").toString();
        JsonlDeadLetterStore store = store(dir);
        store.write(record(DeadLetterErrorType.QUEUE_OVERFLOW, 1));
        store.write(record(DeadLetterErrorType.UNKNOWN, 2));

        Path file = tempDir.resolve("append").resolve(java.time.LocalDate.now() + ".jsonl");
        List<String> lines = Files.readAllLines(file);
        assertThat(lines).hasSize(2);
        assertThat(objectMapper.readTree(lines.get(0)).get("errorType").asText())
                .isEqualTo("QUEUE_OVERFLOW");
        assertThat(objectMapper.readTree(lines.get(1)).get("errorType").asText())
                .isEqualTo("UNKNOWN");
    }

    @Test
    void writeFailureDoesNotPropagate() {
        // 指向一个已存在的普通文件作为目录，force createDirectories 失败
        Path blockingFile = tempDir.resolve("not-a-dir");
        assertThatCode(() -> {
            try {
                Files.writeString(blockingFile, "occupied");
            } catch (Exception ignored) {
                // setup
            }
            IngestProperties properties = new IngestProperties();
            properties.setDeadLetterDir(blockingFile.toString());
            new JsonlDeadLetterStore(objectMapper, properties).write(record(DeadLetterErrorType.DATA, 1));
        }).doesNotThrowAnyException();
    }
}
