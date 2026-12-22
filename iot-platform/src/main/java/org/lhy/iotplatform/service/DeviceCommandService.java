package org.lhy.iotplatform.service;

import org.lhy.iotplatform.dto.command.CommandAckEvent;
import org.lhy.iotplatform.dto.command.CommandStatusResponse;
import org.lhy.iotplatform.dto.control.PointControlResponse;
import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;

import java.math.BigDecimal;

public interface DeviceCommandService {

    PointControlResponse sendCommand(String deviceId, String pointKey, BigDecimal value);

    CommandStatusResponse getCommand(String commandId);

    PageResult<CommandStatusResponse> listCommands(PageRequest pageRequest, String deviceId, String status);

    void cancelCommand(String commandId);

    PointControlResponse retryCommand(String commandId);

    void applyAck(CommandAckEvent event);

    int scanAndProcess();
}
