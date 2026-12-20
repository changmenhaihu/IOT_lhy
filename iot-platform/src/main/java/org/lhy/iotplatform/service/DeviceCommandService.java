package org.lhy.iotplatform.service;

import org.lhy.iotplatform.dto.command.CommandAckEvent;
import org.lhy.iotplatform.dto.command.CommandStatusResponse;
import org.lhy.iotplatform.dto.control.PointControlResponse;

import java.math.BigDecimal;

public interface DeviceCommandService {

    PointControlResponse sendCommand(String deviceId, String pointKey, BigDecimal value);

    CommandStatusResponse getCommand(String commandId);

    void applyAck(CommandAckEvent event);

    int scanAndProcess();
}
