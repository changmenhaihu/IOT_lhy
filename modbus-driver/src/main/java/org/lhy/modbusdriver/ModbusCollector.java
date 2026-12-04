package org.lhy.modbusdriver;

import com.intelligt.modbus.jlibmodbus.master.ModbusMaster;
import com.intelligt.modbus.jlibmodbus.master.ModbusMasterFactory;
import com.intelligt.modbus.jlibmodbus.tcp.TcpParameters;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.locks.ReentrantLock;
@Component
public class ModbusCollector implements CommandLineRunner {

    @Override
    public void run(String... args) throws  Exception{
        //1,建立Modbus连接
        TcpParameters tcp = new TcpParameters();
        tcp.setHost(InetAddress.getByName("127.0.0.1"));
        tcp.setPort(1502);
        ModbusMaster master = ModbusMasterFactory.createModbusMasterTCP(tcp);
        master.connect();

        //2,建立MQTT连接
        MqttClient mqttClient =
                new MqttClient("tcp://localhost:1883","modbus-driver-01",new MemoryPersistence());
        MqttConnectOptions options = new MqttConnectOptions();
        options.setAutomaticReconnect(true);
        mqttClient.connect(options);

        //3,创建通道锁（RS485半双工总线保护
        ReentrantLock channellock = new ReentrantLock();
        System.out.println("驱动进程启动，开始采集...");

        //订阅iot-platform发来的指令
        mqttClient.subscribe("device/sim-01/cmd",((topic, message) -> {
            String payload = new String(message.getPayload(),StandardCharsets.UTF_8);
            System.out.println("[Driver]收到控制指令："+payload);

            try {
                int newValue = Integer.parseInt(payload.trim());

                channellock.lock();//加锁
                try {
                    //向从站ID=1 地址=0 的寄存器写入新值
                    master.writeSingleRegister(1,0,newValue);
                    System.out.println("[Driver]成功写入寄存器 值变为:"+newValue);
                }finally {
                    channellock.unlock(); //释放锁
                }
            }catch (Exception e){
                System.out.println("× [Driver]写入寄存器失败："+e.getMessage());
            }
        }));

        System.out.println("驱动进程启动，开始采集 ....");
        //开启一个死循环 每2秒采集一次发给MQTT
        new Thread(()->{
            while (true) {
                //获取总线锁
                channellock.lock();

                try {
                    //读取十个寄存器
                    int[] registers = master.readHoldingRegisters(1,0,10);

                    //简单拼接成JSON格式
                    String json = String.format("{\"deviceId\":\"sim-01\",\"value\":%d}", registers[0]);

                    //发布到MQTT
                    mqttClient.publish("device/sim-01/data",json.getBytes(StandardCharsets.UTF_8),1,false);

                    System.out.println("已发送至MQTT："+json);
                }catch (Exception e){
                    System.err.println("采集异常："+e.getMessage());
                }finally {
                    channellock.unlock();
                }

                try {
                    Thread.sleep(5000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }).start();

        new CountDownLatch(1).await();
    }
}
