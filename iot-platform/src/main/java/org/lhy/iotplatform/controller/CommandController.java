package org.lhy.iotplatform.controller;

import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.annotation.OperateLog;
import org.lhy.iotplatform.annotation.RequirePerm;
import org.lhy.iotplatform.audit.AuditModule;
import org.lhy.iotplatform.dto.command.CommandStatusResponse;
import org.lhy.iotplatform.dto.control.PointControlResponse;
import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.service.DeviceCommandService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/commands")
@RequiredArgsConstructor
public class CommandController {

    private final DeviceCommandService deviceCommandService;

    @GetMapping("/{commandId}")
    @RequirePerm("command:query")
    public CommandStatusResponse getCommand(@PathVariable String commandId) {
        return deviceCommandService.getCommand(commandId);
    }

    @GetMapping
    @RequirePerm("command:query")
    public PageResult<CommandStatusResponse> listCommands(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size,
            @RequestParam(required = false) String deviceId,
            @RequestParam(required = false) String status) {
        return deviceCommandService.listCommands(PageRequest.of(page, size), deviceId, status);
    }

    @PostMapping("/{commandId}/cancel")
    @RequirePerm("control:execute")
    @OperateLog(module = AuditModule.CONTROL, action = "取消控制指令")
    public CommandStatusResponse cancelCommand(@PathVariable String commandId) {
        deviceCommandService.cancelCommand(commandId);
        return deviceCommandService.getCommand(commandId);
    }

    @PostMapping("/{commandId}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @RequirePerm("control:execute")
    @OperateLog(module = AuditModule.CONTROL, action = "人工重试控制指令")
    public PointControlResponse retryCommand(@PathVariable String commandId) {
        return deviceCommandService.retryCommand(commandId);
    }
}
