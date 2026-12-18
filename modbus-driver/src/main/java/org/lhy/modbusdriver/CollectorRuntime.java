package org.lhy.modbusdriver;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.modbusdriver.collector.CollectorConfigLoader;
import org.lhy.modbusdriver.collector.CollectorTaskScheduler;
import org.lhy.modbusdriver.collector.CommandHandler;
import org.lhy.modbusdriver.collector.DeviceConnectionManager;
import org.lhy.modbusdriver.collector.HeartbeatPublisher;
import org.lhy.modbusdriver.collector.MqttGateway;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Component
@RequiredArgsConstructor
public class CollectorRuntime implements CommandLineRunner {

    private final MqttGateway mqttGateway;
    private final CommandHandler commandHandler;
    private final CollectorConfigLoader configLoader;
    private final CollectorTaskScheduler taskScheduler;
    private final HeartbeatPublisher heartbeatPublisher;
    private final DeviceConnectionManager connectionManager;

    private final AtomicBoolean shuttingDown = new AtomicBoolean(false);

    @Override
    public void run(String... args) throws Exception {
        mqttGateway.setCommandHandler(commandHandler);
        mqttGateway.connect();
        configLoader.loadNow();
        log.info("采集驱动启动完成 collectorId={}", mqttGateway.getCollectorId());
    }

    @PreDestroy
    public void shutdown() {
        if (!shuttingDown.compareAndSet(false, true)) {
            return;
        }
        log.info("开始关闭采集驱动...");
        configLoader.stop();
        taskScheduler.shutdown();
        heartbeatPublisher.stop();
        mqttGateway.close();
        connectionManager.closeAll();
        log.info("采集驱动关闭完成");
    }
}
