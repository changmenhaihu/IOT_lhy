package org.lhy.modbusdriver.collector;

import com.intelligt.modbus.jlibmodbus.exception.ModbusIOException;
import com.intelligt.modbus.jlibmodbus.master.ModbusMaster;
import com.intelligt.modbus.jlibmodbus.master.ModbusMasterFactory;
import com.intelligt.modbus.jlibmodbus.tcp.TcpParameters;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.modbusdriver.config.CollectorProperties;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.DeviceConfig;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

@Slf4j
@Component
@RequiredArgsConstructor
public class DeviceConnectionManager {

    private static final int MODBUS_RESPONSE_TIMEOUT_MS = 3000;
    private static final long CLOSE_LOCK_TIMEOUT_SECONDS = 3;

    private final CollectorProperties properties;
    private final Map<String, DeviceSession> sessions = new ConcurrentHashMap<>();

    public <T> AccessResult<T> execute(DeviceConfig device, ModbusAction<T> action) throws Exception {
        DeviceSession session = sessions.computeIfAbsent(device.deviceId(), DeviceSession::new);
        boolean locked;
        try {
            locked = session.lock.tryLock(properties.getDeviceLockWaitMs(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return AccessResult.skipped();
        }
        if (!locked) {
            log.debug("设备 {} 采集通道忙，跳过本轮", device.deviceId());
            return AccessResult.skipped();
        }

        try {
            session.reconfigure(device);
            if (!ensureConnected(session, device)) {
                return AccessResult.unreachable();
            }
            try {
                T value = action.run(session.master);
                session.onSuccess();
                return AccessResult.ok(value);
            } catch (ModbusIOException e) {
                session.onIoFailure(e);
                throw e;
            }
        } finally {
            session.lock.unlock();
        }
    }

    public void prune(Set<String> activeDeviceIds) {
        for (String deviceId : List.copyOf(sessions.keySet())) {
            if (!activeDeviceIds.contains(deviceId)) {
                closeAndRemove(deviceId, "设备已不在采集配置中");
            }
        }
    }

    public void closeAll() {
        for (String deviceId : List.copyOf(sessions.keySet())) {
            closeAndRemove(deviceId, "驱动关闭");
        }
    }

    private boolean ensureConnected(DeviceSession session, DeviceConfig device) {
        if (session.master != null && session.master.isConnected()) {
            return true;
        }
        long now = System.currentTimeMillis();
        if (now < session.nextConnectAt) {
            log.debug("设备 {} 处于重连退避，{} ms 后重试",
                    device.deviceId(), session.nextConnectAt - now);
            return false;
        }

        session.closeMaster();
        try {
            TcpParameters tcp = new TcpParameters();
            tcp.setHost(InetAddress.getByName(device.host()));
            tcp.setPort(device.port());
            ModbusMaster master = ModbusMasterFactory.createModbusMasterTCP(tcp);
            master.setResponseTimeout(MODBUS_RESPONSE_TIMEOUT_MS);
            master.connect();
            session.master = master;
            session.connectFailures = 0;
            session.nextConnectAt = 0;
            log.info("设备 {} Modbus 已连接 {}:{}", device.deviceId(), device.host(), device.port());
            return true;
        } catch (Exception e) {
            session.connectFailures++;
            long delay = backoff(session.connectFailures);
            session.nextConnectAt = System.currentTimeMillis() + delay;
            session.closeMaster();
            log.warn("设备 {} Modbus 连接失败，{} ms 后重试: {}",
                    device.deviceId(), delay, e.toString());
            return false;
        }
    }

    private long backoff(int failures) {
        long base = Math.max(1, properties.getReconnectBaseBackoffMs());
        long max = Math.max(base, properties.getReconnectMaxBackoffMs());
        int shift = Math.min(Math.max(0, failures - 1), 20);
        long exponential = base << shift;
        if (exponential <= 0 || exponential > max) {
            exponential = max;
        }
        double jitter = 0.8 + ThreadLocalRandom.current().nextDouble() * 0.4;
        return Math.max(1, Math.min(max, (long) (exponential * jitter)));
    }

    private void closeAndRemove(String deviceId, String reason) {
        DeviceSession session = sessions.get(deviceId);
        if (session == null) {
            return;
        }
        boolean locked = false;
        try {
            locked = session.lock.tryLock(CLOSE_LOCK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!locked) {
            log.warn("获取锁超时，放弃断开 Modbus 模拟器连接（设备 {}，等待 {} 秒）；采集线程可能因网络异常阻塞",
                    deviceId, CLOSE_LOCK_TIMEOUT_SECONDS);
            return;
        }

        try {
            session.closeMaster();
            sessions.remove(deviceId, session);
            log.info("设备 {} Modbus 连接已关闭（{}）", deviceId, reason);
        } finally {
            session.lock.unlock();
        }
    }

    @FunctionalInterface
    public interface ModbusAction<T> {
        T run(ModbusMaster master) throws Exception;
    }

    public record AccessResult<T>(boolean executed, boolean deviceUnreachable, T value) {

        public static <T> AccessResult<T> skipped() {
            return new AccessResult<>(false, false, null);
        }

        public static <T> AccessResult<T> unreachable() {
            return new AccessResult<>(false, true, null);
        }

        public static <T> AccessResult<T> ok(T value) {
            return new AccessResult<>(true, false, value);
        }
    }

    private final class DeviceSession {

        private final String deviceId;
        private final ReentrantLock lock = new ReentrantLock();
        private volatile ModbusMaster master;
        private volatile String endpoint;
        private volatile long nextConnectAt;
        private volatile int connectFailures;

        private DeviceSession(String deviceId) {
            this.deviceId = deviceId;
        }

        private void reconfigure(DeviceConfig device) {
            String newEndpoint = device.host() + ":" + device.port();
            if (endpoint == null) {
                endpoint = newEndpoint;
                return;
            }
            if (!newEndpoint.equals(endpoint)) {
                log.info("设备 {} 连接参数变化 {} -> {}，重建连接", deviceId, endpoint, newEndpoint);
                closeMaster();
                endpoint = newEndpoint;
                connectFailures = 0;
                nextConnectAt = 0;
            }
        }

        private void onSuccess() {
            connectFailures = 0;
            nextConnectAt = 0;
        }

        private void onIoFailure(Exception e) {
            closeMaster();
            connectFailures++;
            long delay = backoff(connectFailures);
            nextConnectAt = System.currentTimeMillis() + delay;
            log.warn("设备 {} Modbus 通信异常，{} ms 后重连: {}", deviceId, delay, e.toString());
        }

        private void closeMaster() {
            ModbusMaster current = master;
            master = null;
            if (current == null) {
                return;
            }
            try {
                if (current.isConnected()) {
                    current.disconnect();
                }
            } catch (Exception e) {
                log.warn("设备 {} Modbus 连接关闭失败: {}", deviceId, e.toString());
            }
        }
    }
}
