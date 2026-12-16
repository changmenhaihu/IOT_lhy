package org.lhy.iotplatform.ingest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.lhy.iotplatform.config.IngestQualityProperties;
import org.lhy.iotplatform.entity.Device;
import org.lhy.iotplatform.entity.DevicePoint;
import org.lhy.iotplatform.mapper.DeviceMapper;
import org.lhy.iotplatform.mapper.DevicePointMapper;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IngestDeviceRegistryTest {

    @Mock
    private DeviceMapper deviceMapper;
    @Mock
    private DevicePointMapper devicePointMapper;

    private final AtomicLong now = new AtomicLong(1_000L);

    @Test
    void distinguishesEnabledDisabledAndUnknownEntities() {
        when(deviceMapper.selectList(any())).thenReturn(List.of(
                device("sim-01", true),
                device("sim-02", false),
                device("sim-03", true)));
        when(devicePointMapper.selectList(any())).thenReturn(List.of(
                point("sim-01", "value", true),
                point("sim-01", "broken", false),
                point("sim-02", "value", true),
                point("sim-03", "temperature", false)));
        when(deviceMapper.selectOne(any())).thenReturn(device("sim-01", true));
        when(devicePointMapper.selectOne(any())).thenReturn(null);

        IngestDeviceRegistry registry = registry(5_000);
        registry.refresh();

        assertTrue(registry.check("sim-01", "value").isEmpty());
        assertEquals(Optional.of(IngestRejectionReason.POINT_DISABLED),
                registry.check("sim-01", "broken"));
        assertEquals(Optional.of(IngestRejectionReason.DEVICE_DISABLED),
                registry.check("sim-02", "value"));
        assertEquals(Optional.of(IngestRejectionReason.POINT_DISABLED),
                registry.check("sim-03", "temperature"));
        assertEquals(Optional.of(IngestRejectionReason.UNKNOWN_POINT),
                registry.check("sim-01", "temperature"));
    }

    @Test
    void refreshReflectsChangesAndRetainsSnapshotWhenRefreshFails() {
        Device device = device("sim-01", true);
        when(deviceMapper.selectList(any()))
                .thenReturn(List.of(device))
                .thenReturn(List.of(device))
                .thenThrow(new RuntimeException("db down"));
        when(devicePointMapper.selectList(any()))
                .thenReturn(List.of(point("sim-01", "value", true)))
                .thenReturn(List.of(point("sim-01", "value", false)));

        IngestDeviceRegistry registry = registry(5_000);
        registry.refresh();
        assertTrue(registry.check("sim-01", "value").isEmpty());

        registry.refresh();
        assertEquals(Optional.of(IngestRejectionReason.POINT_DISABLED),
                registry.check("sim-01", "value"));

        registry.refresh();
        assertEquals(Optional.of(IngestRejectionReason.POINT_DISABLED),
                registry.check("sim-01", "value"));

        verify(deviceMapper, times(3)).selectList(any());
    }

    @Test
    void refreshReflectsDeletedPoint() {
        Device device = device("sim-01", true);
        when(deviceMapper.selectList(any())).thenReturn(List.of(device));
        when(devicePointMapper.selectList(any()))
                .thenReturn(List.of(point("sim-01", "value", true)))
                .thenReturn(List.of());
        when(deviceMapper.selectOne(any())).thenReturn(device);
        when(devicePointMapper.selectOne(any())).thenReturn(null);

        IngestDeviceRegistry registry = registry(5_000);
        registry.refresh();
        assertTrue(registry.check("sim-01", "value").isEmpty());

        registry.refresh();
        assertEquals(Optional.of(IngestRejectionReason.UNKNOWN_POINT),
                registry.check("sim-01", "value"));
    }

    @Test
    void cacheMissFallsBackToDatabaseAndRefreshesSnapshot() {
        Device device = device("sim-01", true);
        DevicePoint point = point("sim-01", "value", true);
        when(deviceMapper.selectList(any()))
                .thenReturn(List.of())
                .thenReturn(List.of(device));
        when(devicePointMapper.selectList(any()))
                .thenReturn(List.of())
                .thenReturn(List.of(point));
        when(deviceMapper.selectOne(any())).thenReturn(device);
        when(devicePointMapper.selectOne(any())).thenReturn(point);

        IngestDeviceRegistry registry = registry(5_000);
        registry.refresh();

        assertTrue(registry.check("sim-01", "value").isEmpty());
        verify(deviceMapper, times(1)).selectOne(any());

        assertTrue(registry.check("sim-01", "value").isEmpty());
        verify(deviceMapper, times(1)).selectOne(any());
    }

    @Test
    void negativeCacheSuppressesRepeatedLookupsUntilExpiry() {
        when(deviceMapper.selectList(any())).thenReturn(List.of());
        when(devicePointMapper.selectList(any())).thenReturn(List.of());
        when(deviceMapper.selectOne(any())).thenReturn(null);

        IngestDeviceRegistry registry = registry(5_000);
        registry.refresh();

        assertEquals(Optional.of(IngestRejectionReason.UNKNOWN_DEVICE),
                registry.check("ghost", "value"));
        assertEquals(Optional.of(IngestRejectionReason.UNKNOWN_DEVICE),
                registry.check("ghost", "value"));
        verify(deviceMapper, times(1)).selectOne(any());

        now.addAndGet(5_000);
        assertEquals(Optional.of(IngestRejectionReason.UNKNOWN_DEVICE),
                registry.check("ghost", "value"));
        verify(deviceMapper, times(2)).selectOne(any());
    }

    @Test
    void refreshClearsNegativeCache() {
        when(deviceMapper.selectList(any())).thenReturn(List.of());
        when(devicePointMapper.selectList(any())).thenReturn(List.of());
        when(deviceMapper.selectOne(any())).thenReturn(null);

        IngestDeviceRegistry registry = registry(60_000);
        registry.refresh();

        assertEquals(Optional.of(IngestRejectionReason.UNKNOWN_DEVICE),
                registry.check("ghost", "value"));
        registry.refresh();
        assertEquals(Optional.of(IngestRejectionReason.UNKNOWN_DEVICE),
                registry.check("ghost", "value"));
        verify(deviceMapper, times(2)).selectOne(any());
    }

    @Test
    void lookupFailureIsRejectedWithoutNegativeCaching() {
        when(deviceMapper.selectList(any())).thenReturn(List.of());
        when(devicePointMapper.selectList(any())).thenReturn(List.of());
        when(deviceMapper.selectOne(any()))
                .thenThrow(new RuntimeException("db down"))
                .thenReturn(null);

        IngestDeviceRegistry registry = registry(5_000);
        registry.refresh();

        assertEquals(Optional.of(IngestRejectionReason.REGISTRY_UNAVAILABLE),
                registry.check("ghost", "value"));
        assertEquals(Optional.of(IngestRejectionReason.UNKNOWN_DEVICE),
                registry.check("ghost", "value"));
        verify(deviceMapper, times(2)).selectOne(any());
    }

    private IngestDeviceRegistry registry(long negativeCacheTtlMs) {
        IngestQualityProperties properties = new IngestQualityProperties();
        properties.setNegativeCacheTtlMs(negativeCacheTtlMs);
        return new IngestDeviceRegistry(deviceMapper, devicePointMapper, properties, now::get);
    }

    private static Device device(String deviceId, boolean enabled) {
        Device device = new Device();
        device.setDeviceId(deviceId);
        device.setEnabled(enabled);
        return device;
    }

    private static DevicePoint point(String deviceId, String pointKey, boolean enabled) {
        DevicePoint point = new DevicePoint();
        point.setDeviceId(deviceId);
        point.setPointKey(pointKey);
        point.setEnabled(enabled);
        return point;
    }
}
