package org.lhy.iotplatform.controller; // 注意这里变成了小写的 controller

import jakarta.annotation.PostConstruct;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ControlController {

    private MqttClient client;

    @PostConstruct
    public void init() {
        System.out.println("🎤 [Platform] 1. 开始执行 ControlController 的 init 方法...");
        try {
            // 加上时间戳，防止客户端ID冲突
            String clientId = "platform-publisher-" + System.currentTimeMillis();
            client = new MqttClient("tcp://localhost:1883", clientId, new MemoryPersistence());
            MqttConnectOptions options = new MqttConnectOptions();
            options.setAutomaticReconnect(true);

            System.out.println("🎤 [Platform] 2. 尝试连接 EMQX...");
            client.connect(options);
            System.out.println("🎤 [Platform] 3. MQTT 发布者连接成功！");

        } catch (Exception e) {
            System.err.println("❌ [Platform] MQTT 发布者连接失败: " + e.getMessage());
        }
    }

    @PostMapping("/control")
    public String sendCommand(@RequestParam int value){
        System.out.println("🎤 [Platform] 收到 HTTP 请求，指令值: " + value);

        if (client == null || !client.isConnected()) {
            return "发送失败：MQTT 客户端未连接！请检查启动日志。";
        }

        try {
            String payload = String.valueOf(value);
            client.publish("device/sim-01/cmd", payload.getBytes(), 1, false);
            System.out.println("🎤 [Platform] MQTT 指令下发成功: " + value);
            return "发送指令成功: " + value;
        } catch (Exception e){
            return "发送失败: " + e.getMessage();
        }
    }
}