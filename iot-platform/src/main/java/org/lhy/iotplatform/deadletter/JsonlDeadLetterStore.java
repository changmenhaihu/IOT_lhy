package org.lhy.iotplatform.deadletter;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.config.IngestProperties;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 基于本地 JSONL 文件的死信存储实现（默认实现）。
 * <p>
 * 按天分片写入 {@code iot.ingest.dead-letter-dir} 下的 {@code yyyy-MM-dd.jsonl}，
 * 每行一条 JSON 记录。写入失败只记录日志、不向上抛出，符合
 * {@link DeadLetterStore} 的尽力而为约定。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JsonlDeadLetterStore implements DeadLetterStore {

    private final ObjectMapper objectMapper;
    private final IngestProperties ingestProperties;

    @Override
    public synchronized void write(DeadLetterRecord record) {
        Path file = null;
        try {
            Path dir = Paths.get(ingestProperties.getDeadLetterDir());
            Files.createDirectories(dir);
            file = dir.resolve(LocalDate.now() + ".jsonl");

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("deviceId", record.deviceId());
            payload.put("pointKey", record.pointKey());
            payload.put("metricValue", record.metricValue());
            payload.put("eventTime", record.eventTime());
            payload.put("receivedAt", record.receivedAt());

            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("failedAt", record.failedAt().toString());
            entry.put("errorType", record.errorType().name());
            entry.put("error", record.error());
            entry.put("attempts", record.attempts());
            entry.put("payload", payload);

            String line = objectMapper.writeValueAsString(entry);
            Files.writeString(file, line + System.lineSeparator(),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            log.error("数据已写入死信 file={} deviceId={} receivedAt={} attempts={} errorType={}",
                    file, record.deviceId(), record.receivedAt(), record.attempts(), record.errorType());
        } catch (Exception e) {
            log.error("写入死信失败，数据丢失 file={} record={}", file, record, e);
        }
    }
}
