package org.lhy.iotplatform;


import lombok.RequiredArgsConstructor;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.lhy.iotplatform.service.DeviceDataService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.concurrent.CountDownLatch;

@RequiredArgsConstructor
@Component
public class DataSubscriber implements CommandLineRunner {
    private final DeviceDataService deviceDataService;
    @Override
    public void run(String... args) throws Exception {
        // 1. 建立 MQTT 连接 (作为订阅者)
        MqttClient client = new MqttClient(
                "tcp://localhost:1883",
                "iot-platform-sub",
                new MemoryPersistence()
        );

        MqttConnectOptions options = new MqttConnectOptions();
        options.setAutomaticReconnect(true);
        options.setCleanSession(false);

        client.connect(options);
        System.out.println("✅ [Platform] MQTT 已连接至 EMQX");


        // 2. 订阅 Driver 发来的数据主题
        String topic = "device/sim-01/data";
        client.subscribe(topic, (t, message) -> {
            String payload = new String(message.getPayload());
            // 这里先简单打印，下一步我们会把它存入 MySQL
            System.out.println("📥 [Platform] 收到来自 " + t + " 的数据: " + payload);
            // 交给你之前写好的链路：解析 → 队列 → 批量入库
            deviceDataService.onMessage(payload);
        });
        System.out.println("👂 [Platform] 已订阅 " + topic + "，等待数据...");

        // 阻塞主线程
        new CountDownLatch(1).await();
    }
}