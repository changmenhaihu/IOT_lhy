package org.lhy.iotplatform.ingest;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.config.IngestQualityProperties;
import org.lhy.iotplatform.entity.Device;
import org.lhy.iotplatform.entity.DevicePoint;
import org.lhy.iotplatform.event.DeviceConfigChangedEvent;
import org.lhy.iotplatform.mapper.DeviceMapper;
import org.lhy.iotplatform.mapper.DevicePointMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

@Slf4j
@Component
public class IngestDeviceRegistry {

    private static final int MAX_NEGATIVE_CACHE_SIZE = 10_000;

    private final DeviceMapper deviceMapper;
    private final DevicePointMapper devicePointMapper;
    private final IngestQualityProperties properties;
    private final LongSupplier clock;

    private final ConcurrentHashMap<String, NegativeEntry> negativeCache = new ConcurrentHashMap<>();
    private volatile Snapshot snapshot = Snapshot.EMPTY;

    @Autowired
    public IngestDeviceRegistry(DeviceMapper deviceMapper, DevicePointMapper devicePointMapper,
                                IngestQualityProperties properties) {
        this(deviceMapper, devicePointMapper, properties, System::currentTimeMillis);
    }

    IngestDeviceRegistry(DeviceMapper deviceMapper, DevicePointMapper devicePointMapper,
                         IngestQualityProperties properties, LongSupplier clock) {
        this.deviceMapper = deviceMapper;
        this.devicePointMapper = devicePointMapper;
        this.properties = properties;
        this.clock = clock;
    }

    @PostConstruct
    public void init() {
        refresh();
    }

    @Scheduled(fixedDelayString = "${iot.ingest.quality.refresh-interval-ms:30000}")
    public void refresh() {
        try {
            List<Device> devices = deviceMapper.selectList(null);
            List<DevicePoint> points = devicePointMapper.selectList(null);

            Map<String, Map<String, Boolean>> pointsByDevice = new HashMap<>();
            for (DevicePoint point : points) {
                pointsByDevice.computeIfAbsent(point.getDeviceId(), key -> new HashMap<>())
                        .put(point.getPointKey(), Boolean.TRUE.equals(point.getEnabled()));
            }

            Map<String, DeviceEntry> deviceEntries = new HashMap<>();
            for (Device device : devices) {
                Map<String, Boolean> pointsOfDevice = pointsByDevice.getOrDefault(
                        device.getDeviceId(), Map.of());
                deviceEntries.put(device.getDeviceId(), new DeviceEntry(
                        Boolean.TRUE.equals(device.getEnabled()), Map.copyOf(pointsOfDevice)));
            }

            Snapshot updated = new Snapshot(Map.copyOf(deviceEntries));
            Snapshot previous = snapshot;
            snapshot = updated;
            negativeCache.clear();
            if (!updated.equals(previous)) {
                log.info("入库质量注册表已更新 devices={} points={}", devices.size(), points.size());
            } else {
                log.debug("入库质量注册表刷新完成 devices={} points={}", devices.size(), points.size());
            }
        } catch (Exception e) {
            log.warn("入库质量注册表刷新失败，保留旧快照: {}", e.toString());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDeviceConfigChanged(DeviceConfigChangedEvent event) {
        refresh();
    }

    public Optional<IngestRejectionReason> check(String deviceId, String pointKey) {
        Snapshot current = snapshot;
        DeviceEntry device = current.devices().get(deviceId);
        if (device != null) {
            if (!device.enabled()) {
                return Optional.of(IngestRejectionReason.DEVICE_DISABLED);
            }
            Boolean pointEnabled = device.points().get(pointKey);
            if (pointEnabled != null) {
                return pointEnabled
                        ? Optional.empty()
                        : Optional.of(IngestRejectionReason.POINT_DISABLED);
            }
        }
        return lookupOnMiss(deviceId, pointKey);
    }

    private Optional<IngestRejectionReason> lookupOnMiss(String deviceId, String pointKey) {
        String cacheKey = deviceId + '\0' + pointKey;
        long now = clock.getAsLong();
        NegativeEntry cached = negativeCache.get(cacheKey);
        if (cached != null) {
            if (cached.expiresAt() > now) {
                return Optional.of(cached.reason());
            }
            negativeCache.remove(cacheKey, cached);
        }

        try {
            Device device = deviceMapper.selectOne(new LambdaQueryWrapper<Device>()
                    .eq(Device::getDeviceId, deviceId));
            if (device == null) {
                return negative(cacheKey, IngestRejectionReason.UNKNOWN_DEVICE, now);
            }
            if (!Boolean.TRUE.equals(device.getEnabled())) {
                return negative(cacheKey, IngestRejectionReason.DEVICE_DISABLED, now);
            }
            DevicePoint point = devicePointMapper.selectOne(new LambdaQueryWrapper<DevicePoint>()
                    .eq(DevicePoint::getDeviceId, deviceId)
                    .eq(DevicePoint::getPointKey, pointKey));
            if (point == null) {
                return negative(cacheKey, IngestRejectionReason.UNKNOWN_POINT, now);
            }
            if (!Boolean.TRUE.equals(point.getEnabled())) {
                return negative(cacheKey, IngestRejectionReason.POINT_DISABLED, now);
            }
            refresh();
            return Optional.empty();
        } catch (Exception e) {
            log.warn("回源查询设备点位配置失败 deviceId={} pointKey={}: {}", deviceId, pointKey, e.toString());
            return Optional.of(IngestRejectionReason.REGISTRY_UNAVAILABLE);
        }
    }

    private Optional<IngestRejectionReason> negative(String cacheKey, IngestRejectionReason reason, long now) {
        long ttl = properties.getNegativeCacheTtlMs();
        if (ttl > 0) {
            if (negativeCache.size() >= MAX_NEGATIVE_CACHE_SIZE) {
                negativeCache.clear();
            }
            negativeCache.put(cacheKey, new NegativeEntry(reason, now + ttl));
        }
        return Optional.of(reason);
    }

    private record Snapshot(Map<String, DeviceEntry> devices) {
        private static final Snapshot EMPTY = new Snapshot(Map.of());
    }

    private record DeviceEntry(boolean enabled, Map<String, Boolean> points) {
    }

    private record NegativeEntry(IngestRejectionReason reason, long expiresAt) {
    }
}
