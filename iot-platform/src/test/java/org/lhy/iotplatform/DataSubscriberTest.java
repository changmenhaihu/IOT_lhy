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
}
