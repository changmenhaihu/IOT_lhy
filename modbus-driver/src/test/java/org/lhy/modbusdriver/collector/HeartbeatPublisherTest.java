package org.lhy.modbusdriver.collector;

import org.junit.jupiter.api.Test;
import org.lhy.modbusdriver.collector.DeviceHealthTracker.DeviceHealth;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class HeartbeatPublisherTest {

    @Test
    void publishesHealthForTrackedDevicesAndStopsCleanly() {
        MqttGateway gateway = mock(MqttGateway.class);
        DeviceHealthTracker tracker = new DeviceHealthTracker();
        HeartbeatPublisher publisher = new HeartbeatPublisher(gateway, tracker);

        publisher.updateDevices(List.of("dev-1", "dev-2", "  "));
        assertThat(publisher.trackedDevices()).containsExactlyInAnyOrder("dev-1", "dev-2");
        assertThat(tracker.snapshot("dev-1")).isEqualTo(DeviceHealth.UNKNOWN);

        tracker.recordSuccess("dev-1", 1000L);
        tracker.recordFailure("dev-1");
        tracker.recordFailure("dev-2");
        publisher.publishOnce();

        verify(gateway).publishHeartbeat("dev-1", false, 1000L);
        verify(gateway).publishHeartbeat("dev-2", false, null);

        reset(gateway);
        tracker.recordSuccess("dev-2", 2000L);
        publisher.updateDevices(List.of("dev-2"));
        assertThat(publisher.trackedDevices()).containsExactly("dev-2");
        assertThat(tracker.snapshot("dev-1")).isEqualTo(DeviceHealth.UNKNOWN);

        publisher.publishOnce();
        verify(gateway).publishHeartbeat("dev-2", true, 2000L);

        reset(gateway);
        publisher.stop();
        publisher.publishOnce();
        verifyNoInteractions(gateway);
    }
}
