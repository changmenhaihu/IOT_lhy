package org.lhy.iotplatform.deadletter;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.config.IngestProperties;
import org.lhy.iotplatform.entity.DeviceData;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class DeadLetterWriter {

    private final ObjectMapper objectMapper;
    private final IngestProperties ingestProperties;

    public synchronized void write(DeviceData data, int attempts, String errorType, String error) {
        Path file = null;
        try {
            Path dir = Paths.get(ingestProperties.getDeadLetterDir());
            Files.createDirectories(dir);
            file = dir.resolve(LocalDate.now() + ".jsonl");

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("deviceId", data.getDeviceId());
            payload.put("pointKey", data.getPointKey());
            payload.put("metricValue", data.getMetricValue());
            payload.put("receivedAt", data.getReceivedAt());

            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("failedAt", OffsetDateTime.now().toString());
            entry.put("errorType", errorType);
            entry.put("error", error);
            entry.put("attempts", attempts);
            entry.put("payload", payload);

            String line = objectMapper.writeValueAsString(entry);
            Files.writeString(file, line + System.lineSeparator(),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            log.error("数据已写入死信 file={} deviceId={} receivedAt={} attempts={} errorType={}",
                    file, data.getDeviceId(), data.getReceivedAt(), attempts, errorType);
        } catch (Exception e) {
            log.error("写入死信失败，数据丢失 file={} data={}", file, data, e);
        }
    }
}
