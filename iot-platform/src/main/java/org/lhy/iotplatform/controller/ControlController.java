package org.lhy.iotplatform.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.annotation.OperateLog;
import org.lhy.iotplatform.annotation.RequirePerm;
import org.lhy.iotplatform.audit.AuditModule;
import org.lhy.iotplatform.dto.control.PointControlRequest;
import org.lhy.iotplatform.dto.control.PointControlResponse;
import org.lhy.iotplatform.service.DeviceCommandService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/devices/{deviceId}/points/{pointKey}")
@RequiredArgsConstructor
public class ControlController {

    private final DeviceCommandService deviceCommandService;

    @PostMapping("/control")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @RequirePerm("control:execute")
    @OperateLog(module = AuditModule.CONTROL, action = "下发控制指令")
    public PointControlResponse sendCommand(@PathVariable String deviceId,
                                            @PathVariable String pointKey,
                                            @Valid @RequestBody PointControlRequest request) {
        return deviceCommandService.sendCommand(deviceId, pointKey, request.value());
    }
}
