package org.lhy.modbusdriver.collector;

import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class DeviceHealthTracker {

    private final ConcurrentHashMap<String, DeviceHealth> states = new ConcurrentHashMap<>();

    public void recordSuccess(String deviceId, long nowEpochMs) {
        if (deviceId == null || deviceId.isBlank()) {
            return;
        }
        states.put(deviceId, new DeviceHealth(true, nowEpochMs));
    }

    public void recordFailure(String deviceId) {
        if (deviceId == null || deviceId.isBlank()) {
            return;
        }
        states.compute(deviceId, (key, old) -> new DeviceHealth(
                false, old == null ? null : old.lastCollectSuccessAt()));
    }

    public DeviceHealth snapshot(String deviceId) {
        DeviceHealth health = deviceId == null ? null : states.get(deviceId);
        return health == null ? DeviceHealth.UNKNOWN : health;
    }

    public void retainDevices(Set<String> activeDeviceIds) {
        Set<String> keep = activeDeviceIds == null ? Set.of() : activeDeviceIds;
        states.keySet().removeIf(deviceId -> !keep.contains(deviceId));
    }

    public record DeviceHealth(boolean modbusReachable, Long lastCollectSuccessAt) {

        public static final DeviceHealth UNKNOWN = new DeviceHealth(false, null);
    }
}
