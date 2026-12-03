package org.lhy.modbusdriver;

import com.intelligt.modbus.jlibmodbus.master.ModbusMaster;
import com.intelligt.modbus.jlibmodbus.master.ModbusMasterFactory;
import com.intelligt.modbus.jlibmodbus.tcp.TcpParameters;

import java.net.InetAddress;

public class ModbusTest {
    public static void main(String[] args) throws Exception {
        TcpParameters tcp = new TcpParameters();
        tcp.setHost(InetAddress.getByName("127.0.0.1"));
        tcp.setPort(1502);
        ModbusMaster master = ModbusMasterFactory.createModbusMasterTCP(tcp);
        master.connect();
        int[] registers = master.readHoldingRegisters(1, 0, 10);
        for (int i = 0; i < registers.length; i++) {
            System.out.println("寄存器 " + i + " = " + registers[i]);
        }
        master.disconnect();
    }
}