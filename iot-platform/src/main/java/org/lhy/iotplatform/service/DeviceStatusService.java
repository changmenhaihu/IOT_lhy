package org.lhy.iotplatform.service;

import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.dto.status.CollectorStatusEvent;
import org.lhy.iotplatform.dto.status.HeartbeatUpdate;
import org.lhy.iotplatform.entity.DeviceStatusHistory;

import java.time.LocalDateTime;
import java.util.List;

public interface DeviceStatusService {

    void applyHeartbeats(List<HeartbeatUpdate> updates);

    void handleCollectorStatus(CollectorStatusEvent event);

    void markDisabled(String deviceId, LocalDateTime offlineAt);

    int markHeartbeatTimeouts();

    PageResult<DeviceStatusHistory> listStatusHistory(String deviceId, PageRequest pageRequest);
}
