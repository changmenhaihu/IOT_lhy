package org.lhy.modbusdriver.collector;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.modbusdriver.config.CollectorProperties;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Component
@RequiredArgsConstructor
public class CollectorConfigLoader {

    private final RestClient collectorRestClient;
    private final CollectorProperties properties;
    private final TaskRegistry taskRegistry;

    private final AtomicBoolean running = new AtomicBoolean(true);
    private final Object refreshLock = new Object();

    public void loadNow() {
        refresh();
    }

    @Scheduled(fixedDelayString = "${iot.collector.refresh-interval-ms:30000}",
            initialDelayString = "${iot.collector.refresh-interval-ms:30000}")
    public void scheduledRefresh() {
        refresh();
    }

    private void refresh() {
        if (!running.get()) {
            return;
        }
        synchronized (refreshLock) {
            if (!running.get()) {
                return;
            }
            try {
                CollectorConfigResponse snapshot = collectorRestClient.get()
                        .uri(properties.getConfigUrl())
                        .retrieve()
                        .body(CollectorConfigResponse.class);
                if (snapshot == null || snapshot.devices() == null) {
                    log.warn("配置接口返回空快照，保留上一版配置");
                    return;
                }
                taskRegistry.apply(snapshot);
            } catch (Exception e) {
                log.warn("拉取采集配置失败，保留上一版配置: {}", e.toString());
            }
        }
    }

    @PreDestroy
    public void stop() {
        running.set(false);
    }
}
