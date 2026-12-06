package org.lhy.modbusdriver;

import com.intelligt.modbus.jlibmodbus.master.ModbusMaster;
import com.intelligt.modbus.jlibmodbus.master.ModbusMasterFactory;
import com.intelligt.modbus.jlibmodbus.tcp.TcpParameters;
import jakarta.annotation.PreDestroy;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.lhy.modbusdriver.config.ModbusProperties;
import org.lhy.modbusdriver.config.MqttProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

@Component
public class ModbusCollector implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(ModbusCollector.class);
    private static final long COLLECTOR_JOIN_TIMEOUT_MS = 6000;
    private static final long MODBUS_LOCK_TIMEOUT_SECONDS = 3;

    private final ModbusProperties modbusProperties;
    private final MqttProperties mqttProperties;
    private final ReentrantLock channelLock = new ReentrantLock();

    private volatile boolean running = true;
    private ModbusMaster master;
    private MqttClient mqttClient;
    private Thread collectThread;

    public ModbusCollector(ModbusProperties modbusProperties, MqttProperties mqttProperties) {
        this.modbusProperties = modbusProperties;
        this.mqttProperties = mqttProperties;
    }

    @Override
    public void run(String... args) throws Exception {
        TcpParameters tcp = new TcpParameters();
        tcp.setHost(InetAddress.getByName(modbusProperties.getHost()));
        tcp.setPort(modbusProperties.getPort());
        master = ModbusMasterFactory.createModbusMasterTCP(tcp);
        master.connect();
        log.info("Modbus 已连接 {}:{}", modbusProperties.getHost(), modbusProperties.getPort());

        mqttClient = new MqttClient(
                mqttProperties.getBrokerUrl(),
                mqttProperties.getClientId(),
                new MemoryPersistence()
        );
        MqttConnectOptions options = new MqttConnectOptions();
        options.setAutomaticReconnect(true);
        mqttClient.connect(options);
        log.info("MQTT 已连接 broker={}", mqttProperties.getBrokerUrl());

        mqttClient.subscribe(mqttProperties.getCommandTopic(), mqttProperties.getQos(), (topic, message) -> {
            if (!running) {
                return;
            }
            String payload = new String(message.getPayload(), StandardCharsets.UTF_8);
            log.info("收到控制指令: {}", payload);
            try {
                int newValue = Integer.parseInt(payload.trim());
                channelLock.lock();
                try {
                    master.writeSingleRegister(
                            modbusProperties.getSlaveId(),
                            modbusProperties.getStartAddress(),
                            newValue);
                    log.info("写入寄存器成功 value={}", newValue);
                } finally {
                    channelLock.unlock();
                }
            } catch (Exception e) {
                log.error("写入寄存器失败: {}", e.getMessage());
            }
        });

        collectThread = new Thread(this::collectLoop, "modbus-collector");
        collectThread.setDaemon(true);
        collectThread.start();
        log.info("采集线程已启动，周期 {} ms", modbusProperties.getPollIntervalMs());
    }

    private void collectLoop() {
        while (running && !Thread.currentThread().isInterrupted()) {
            channelLock.lock();
            try {
                int[] registers = master.readHoldingRegisters(
                        modbusProperties.getSlaveId(),
                        modbusProperties.getStartAddress(),
                        modbusProperties.getRegisterCount());
                String json = String.format("{\"deviceId\":\"%s\",\"value\":%d}",
                        mqttProperties.getDeviceId(), registers[0]);
                mqttClient.publish(
                        mqttProperties.getDataTopic(),
                        json.getBytes(StandardCharsets.UTF_8),
                        mqttProperties.getQos(),
                        false);
                log.info("已上报数据: {}", json);
            } catch (Exception e) {
                log.error("采集异常: {}", e.getMessage());
            } finally {
                channelLock.unlock();
            }

            try {
                Thread.sleep(modbusProperties.getPollIntervalMs());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        log.info("采集线程已停止");
    }

    @PreDestroy
    public void shutdown() {
        running = false;
        if (collectThread != null) {
            collectThread.interrupt();
            try {
                collectThread.join(COLLECTOR_JOIN_TIMEOUT_MS);
                if (collectThread.isAlive()) {
                    log.warn("采集线程未在 {} ms 内退出，可能阻塞在网络读取", COLLECTOR_JOIN_TIMEOUT_MS);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (mqttClient != null) {
            try {
                if (mqttClient.isConnected()) {
                    mqttClient.disconnect();
                }
                mqttClient.close();
                log.info("MQTT 连接已关闭");
            } catch (MqttException e) {
                log.warn("关闭 MQTT 连接失败", e);
            }
        }
        if (master != null) {
            boolean locked = false;
            try {
                locked = channelLock.tryLock(MODBUS_LOCK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (locked) {
                try {
                    master.disconnect();
                    log.info("Modbus 连接已关闭");
                } catch (Exception e) {
                    log.warn("关闭 Modbus 连接失败", e);
                } finally {
                    channelLock.unlock();
                }
            } else {
                log.warn("获取锁超时，放弃断开 Modbus 模拟器连接（等待 {} 秒）；采集线程可能因网络异常阻塞",
                        MODBUS_LOCK_TIMEOUT_SECONDS);
            }
        }
    }
}
