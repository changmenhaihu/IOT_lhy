package org.lhy.iotplatform;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class DataSubscriberTest {

    @Test
    void extractsDeviceIdFromDataTopic() {
        assertEquals("sim-01", DataSubscriber.extractDeviceId("device/sim-01/data"));
        assertEquals("dev-1", DataSubscriber.extractDeviceId("device/dev-1/data"));
        assertNull(DataSubscriber.extractDeviceId("device//data"));
        assertNull(DataSubscriber.extractDeviceId("device/sim-01/extra/data"));
        assertNull(DataSubscriber.extractDeviceId("device/sim-01/cmd"));
        assertNull(DataSubscriber.extractDeviceId("other/sim-01/data"));
        assertNull(DataSubscriber.extractDeviceId(null));
    }

    @Test
    void extractsHeartbeatDeviceId() {
        assertEquals("sim-01", DataSubscriber.extractHeartbeatDeviceId("device/sim-01/heartbeat"));
        assertEquals("dev-1", DataSubscriber.extractHeartbeatDeviceId("device/dev-1/heartbeat"));
        assertNull(DataSubscriber.extractHeartbeatDeviceId("device//heartbeat"));
        assertNull(DataSubscriber.extractHeartbeatDeviceId("device/sim-01/extra/heartbeat"));
        assertNull(DataSubscriber.extractHeartbeatDeviceId("device/sim-01/data"));
        assertNull(DataSubscriber.extractHeartbeatDeviceId("collector/sim-01/heartbeat"));
        assertNull(DataSubscriber.extractHeartbeatDeviceId(null));
    }

    @Test
    void extractsCollectorIdFromStatusTopic() {
        assertEquals("collector-01", DataSubscriber.extractCollectorId("collector/collector-01/status"));
        assertNull(DataSubscriber.extractCollectorId("collector//status"));
        assertNull(DataSubscriber.extractCollectorId("collector/a/b/status"));
        assertNull(DataSubscriber.extractCollectorId("collector/collector-01/online"));
        assertNull(DataSubscriber.extractCollectorId("device/collector-01/status"));
        assertNull(DataSubscriber.extractCollectorId(null));
    }

    @Test
    void extractsCommandAckDeviceId() {
        assertEquals("sim-01", DataSubscriber.extractCommandAckDeviceId("device/sim-01/cmd/ack"));
        assertEquals("dev-1", DataSubscriber.extractCommandAckDeviceId("device/dev-1/cmd/ack"));
        assertNull(DataSubscriber.extractCommandAckDeviceId("device//cmd/ack"));
        assertNull(DataSubscriber.extractCommandAckDeviceId("device/sim-01/extra/cmd/ack"));
        assertNull(DataSubscriber.extractCommandAckDeviceId("device/sim-01/cmd"));
        assertNull(DataSubscriber.extractCommandAckDeviceId("collector/sim-01/cmd/ack"));
        assertNull(DataSubscriber.extractCommandAckDeviceId(null));
    }
}
