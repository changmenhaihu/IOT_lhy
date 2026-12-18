package org.lhy.modbusdriver.collector;

import org.junit.jupiter.api.Test;
import org.lhy.modbusdriver.collector.DeviceHealthTracker.DeviceHealth;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DeviceHealthTrackerTest {

    @Test
    void tracksReachabilityAndKeepsLastSuccessOnFailure() {
        DeviceHealthTracker tracker = new DeviceHealthTracker();
        assertThat(tracker.snapshot("dev-1")).isEqualTo(DeviceHealth.UNKNOWN);

        tracker.recordSuccess("dev-1", 1000L);
        DeviceHealth success = tracker.snapshot("dev-1");
        assertThat(success.modbusReachable()).isTrue();
        assertThat(success.lastCollectSuccessAt()).isEqualTo(1000L);

        tracker.recordFailure("dev-1");
        DeviceHealth failure = tracker.snapshot("dev-1");
        assertThat(failure.modbusReachable()).isFalse();
        assertThat(failure.lastCollectSuccessAt()).isEqualTo(1000L);

        tracker.recordSuccess("dev-1", 2000L);
        assertThat(tracker.snapshot("dev-1").lastCollectSuccessAt()).isEqualTo(2000L);
    }

    @Test
    void prunesDevicesOutsideActiveSet() {
        DeviceHealthTracker tracker = new DeviceHealthTracker();
        tracker.recordSuccess("dev-1", 1000L);
        tracker.recordFailure("dev-2");

        tracker.retainDevices(Set.of("dev-1"));

        assertThat(tracker.snapshot("dev-1").modbusReachable()).isTrue();
        assertThat(tracker.snapshot("dev-2")).isEqualTo(DeviceHealth.UNKNOWN);
    }
}
