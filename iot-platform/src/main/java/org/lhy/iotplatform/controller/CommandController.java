package org.lhy.iotplatform.controller;

import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.annotation.RequirePerm;
import org.lhy.iotplatform.dto.command.CommandStatusResponse;
import org.lhy.iotplatform.service.DeviceCommandService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/commands")
@RequiredArgsConstructor
public class CommandController {

    private final DeviceCommandService deviceCommandService;

    @GetMapping("/{commandId}")
    @RequirePerm("control:execute")
    public CommandStatusResponse getCommand(@PathVariable String commandId) {
        return deviceCommandService.getCommand(commandId);
    }
}
