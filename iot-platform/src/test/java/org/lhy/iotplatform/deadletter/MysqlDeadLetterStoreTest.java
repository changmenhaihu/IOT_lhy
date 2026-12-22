package org.lhy.iotplatform.deadletter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lhy.iotplatform.config.IngestProperties;
import org.lhy.iotplatform.entity.DeviceDataDeadLetter;
import org.lhy.iotplatform.mapper.DeviceDataDeadLetterMapper;
import org.mockito.ArgumentCaptor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * MySQL 死信存储单元测试：主路径写表、写表失败降级 JSONL、唯一键列兜底与错误截断。
 */
class MysqlDeadLetterStoreTest {

    @TempDir
    Path tempDir;

    private final ObjectMapper objectMapper = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();

    private JsonlDeadLetterStore jsonl(String dir) {
        IngestProperties properties = new IngestProperties();
        properties.setDeadLetterDir(dir);
        return new JsonlDeadLetterStore(objectMapper, properties);
    }

    private DeadLetterRecord record(Double value, LocalDateTime eventTime, String error) {
        return new DeadLetterRecord("dev-1", "temperature", value, eventTime,
                LocalDateTime.of(2026, 12, 22, 10, 15, 31),
                OffsetDateTime.parse("2026-12-22T10:15:32+08:00"),
                DeadLetterErrorType.DATA, error, 3);
    }

    @Test
    void writesToTableAndSkipsJsonlOnSuccess() {
        DeviceDataDeadLetterMapper mapper = mock(DeviceDataDeadLetterMapper.class);
        JsonlDeadLetterStore fallback = jsonl(tempDir.resolve("ok").toString());
        MysqlDeadLetterStore store = new MysqlDeadLetterStore(mapper, fallback);

        store.write(record(23.5, LocalDateTime.of(2026, 12, 22, 10, 15, 30), "模拟入库失败"));

        ArgumentCaptor<DeviceDataDeadLetter> captor = ArgumentCaptor.forClass(DeviceDataDeadLetter.class);
        verify(mapper).upsert(captor.capture(), any(LocalDateTime.class));
        DeviceDataDeadLetter row = captor.getValue();
        assertThat(row.getDeviceId()).isEqualTo("dev-1");
        assertThat(row.getPointKey()).isEqualTo("temperature");
        assertThat(row.getMetricValue()).isEqualTo(23.5);
        assertThat(row.getEventTime()).isEqualTo(LocalDateTime.of(2026, 12, 22, 10, 15, 30));
        assertThat(row.getErrorType()).isEqualTo("DATA");
        assertThat(row.getAttempts()).isEqualTo(3);
        assertThat(tempDir.resolve("ok")).doesNotExist();
    }

    @Test
    void fallsBackToJsonlWhenTableWriteFails() throws Exception {
        DeviceDataDeadLetterMapper mapper = mock(DeviceDataDeadLetterMapper.class);
        when(mapper.upsert(any(), any())).thenThrow(new RuntimeException("db down"));
        String dir = tempDir.resolve("fallback").toString();
        MysqlDeadLetterStore store = new MysqlDeadLetterStore(mapper, jsonl(dir));

        assertThatCode(() -> store.write(record(23.5,
                LocalDateTime.of(2026, 12, 22, 10, 15, 30), "模拟入库失败")))
                .doesNotThrowAnyException();

        Path file = tempDir.resolve("fallback").resolve(java.time.LocalDate.now() + ".jsonl");
        assertThat(Files.exists(file)).isTrue();
        List<String> lines = Files.readAllLines(file);
        assertThat(lines).hasSize(1);
        assertThat(objectMapper.readTree(lines.get(0)).get("payload").get("deviceId").asText())
                .isEqualTo("dev-1");
    }

    @Test
    void nullEventTimeFallsBackToReceivedAtToKeepUniqueKeyEffective() {
        DeviceDataDeadLetterMapper mapper = mock(DeviceDataDeadLetterMapper.class);
        MysqlDeadLetterStore store = new MysqlDeadLetterStore(mapper, jsonl(tempDir.resolve("null").toString()));

        store.write(record(23.5, null, "模拟入库失败"));

        ArgumentCaptor<DeviceDataDeadLetter> captor = ArgumentCaptor.forClass(DeviceDataDeadLetter.class);
        verify(mapper).upsert(captor.capture(), any(LocalDateTime.class));
        // 唯一键列不允许 NULL，否则 MySQL 不去重，防循环失效
        assertThat(captor.getValue().getEventTime()).isEqualTo(LocalDateTime.of(2026, 12, 22, 10, 15, 31));
    }

    @Test
    void truncatesOverlongErrorToColumnLength() {
        DeviceDataDeadLetterMapper mapper = mock(DeviceDataDeadLetterMapper.class);
        MysqlDeadLetterStore store = new MysqlDeadLetterStore(mapper, jsonl(tempDir.resolve("long").toString()));

        store.write(record(23.5, LocalDateTime.of(2026, 12, 22, 10, 15, 30), "x".repeat(2000)));

        ArgumentCaptor<DeviceDataDeadLetter> captor = ArgumentCaptor.forClass(DeviceDataDeadLetter.class);
        verify(mapper).upsert(captor.capture(), any(LocalDateTime.class));
        assertThat(captor.getValue().getError()).hasSize(1024);
    }

    @Test
    void doesNotPropagateWhenBothTableAndFileFail() throws Exception {
        DeviceDataDeadLetterMapper mapper = mock(DeviceDataDeadLetterMapper.class);
        when(mapper.upsert(any(), any())).thenThrow(new RuntimeException("db down"));
        Path blockingFile = tempDir.resolve("not-a-dir");
        Files.writeString(blockingFile, "occupied");
        MysqlDeadLetterStore store = new MysqlDeadLetterStore(mapper, jsonl(blockingFile.toString()));

        assertThatCode(() -> store.write(record(23.5,
                LocalDateTime.of(2026, 12, 22, 10, 15, 30), "模拟入库失败")))
                .doesNotThrowAnyException();
        verify(mapper).upsert(any(), any());
    }

    @Test
    void negativeAttemptsAreNormalizedToZero() {
        DeviceDataDeadLetterMapper mapper = mock(DeviceDataDeadLetterMapper.class);
        MysqlDeadLetterStore store = new MysqlDeadLetterStore(mapper, jsonl(tempDir.resolve("neg").toString()));

        store.write(new DeadLetterRecord("dev-1", "temperature", 1.0,
                LocalDateTime.of(2026, 12, 22, 10, 15, 30),
                LocalDateTime.of(2026, 12, 22, 10, 15, 31),
                OffsetDateTime.parse("2026-12-22T10:15:32+08:00"),
                DeadLetterErrorType.QUEUE_OVERFLOW, "队列已满", -1));

        ArgumentCaptor<DeviceDataDeadLetter> captor = ArgumentCaptor.forClass(DeviceDataDeadLetter.class);
        verify(mapper).upsert(captor.capture(), any(LocalDateTime.class));
        assertThat(captor.getValue().getAttempts()).isZero();
        assertThat(captor.getValue().getErrorType()).isEqualTo("QUEUE_OVERFLOW");
    }
}