package org.lhy.iotplatform.Controller;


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
     //启动连上EMQX
    public void init() throws Exception{
        client = new MqttClient("tcp://localhost:1883","platform-publisher",new MemoryPersistence());
        MqttConnectOptions options = new MqttConnectOptions();
        options.setAutomaticReconnect(true);
        client.connect(options);
    }

    //提供一个HTTP POST接口 例如：http://localhost:8080/api/control?value=888
    @PostMapping("/control")
    public String sendCommand(@RequestParam int value){
        try {
            String payload = String.valueOf(value);
            client.publish("device/sim-01/cmd",payload.getBytes(),1,false);
            return "发送指令成功"+value;
        }catch (Exception e){
            return "发送失败"+e.getMessage();
        }
    }

}
