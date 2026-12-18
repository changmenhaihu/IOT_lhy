package org.lhy.iotplatform.service;

import org.lhy.iotplatform.dto.status.CollectorStatusEvent;
import org.lhy.iotplatform.dto.status.HeartbeatUpdate;

import java.time.LocalDateTime;
import java.util.List;

public interface DeviceStatusService {

    void applyHeartbeats(List<HeartbeatUpdate> updates);

    void handleCollectorStatus(CollectorStatusEvent event);

    void markDisabled(String deviceId, LocalDateTime offlineAt);

    int markHeartbeatTimeouts();
}
