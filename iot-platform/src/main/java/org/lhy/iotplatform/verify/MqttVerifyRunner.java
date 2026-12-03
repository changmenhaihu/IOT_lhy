package org.lhy.iotplatform.verify;

import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.concurrent.CountDownLatch;

@Component
public class MqttVerifyRunner implements CommandLineRunner {

    @Override
    public void run(String... args) throws Exception {
        MqttClient client = new MqttClient(
                "tcp://localhost:1883",
                "test-subscriber",
                new MemoryPersistence()
        );

        MqttConnectOptions options = new MqttConnectOptions();
        options.setAutomaticReconnect(true);
        options.setCleanSession(false);

        client.connect(options);

        client.subscribe("test/topic", (topic, message) ->
                System.out.println("收到: " + new String(message.getPayload()))
        );

        System.out.println("已订阅 test/topic，等待消息...");

        // 阻塞住，防止 main 线程退出导致程序结束
        new CountDownLatch(1).await();
    }
}