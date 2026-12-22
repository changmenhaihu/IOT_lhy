package org.lhy.iotplatform.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.annotation.OperateLog;
import org.lhy.iotplatform.annotation.RequirePerm;
import org.lhy.iotplatform.audit.AuditModule;
import org.lhy.iotplatform.dto.management.DeviceCreateRequest;
import org.lhy.iotplatform.dto.management.DeviceUpdateRequest;
import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.entity.Device;
import org.lhy.iotplatform.entity.DeviceStatusHistory;
import org.lhy.iotplatform.service.DeviceManagementService;
import org.lhy.iotplatform.service.DeviceStatusService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/devices")
@RequiredArgsConstructor
public class DeviceController {

    private final DeviceManagementService deviceManagementService;
    private final DeviceStatusService deviceStatusService;

    @GetMapping
    @RequirePerm("device:view")
    public PageResult<Device> list(@RequestParam(defaultValue = "1") long page,
                                   @RequestParam(defaultValue = "20") long size) {
        return deviceManagementService.pageDevices(PageRequest.of(page, size));
    }

    @GetMapping("/{deviceId}/status/history")
    @RequirePerm("device:view")
    public PageResult<DeviceStatusHistory> statusHistory(@PathVariable String deviceId,
                                                         @RequestParam(defaultValue = "1") long page,
                                                         @RequestParam(defaultValue = "20") long size) {
        return deviceStatusService.listStatusHistory(deviceId, PageRequest.of(page, size));
    }

    @GetMapping("/{deviceId}")
    @RequirePerm("device:view")
    public Device get(@PathVariable String deviceId) {
        return deviceManagementService.getDevice(deviceId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePerm("device:add")
    @OperateLog(module = AuditModule.DEVICE, action = "创建设备")
    public Device create(@Valid @RequestBody DeviceCreateRequest request) {
        return deviceManagementService.createDevice(request);
    }

    @PutMapping("/{deviceId}")
    @RequirePerm("device:update")
    @OperateLog(module = AuditModule.DEVICE, action = "修改设备")
    public Device update(@PathVariable String deviceId,
                         @Valid @RequestBody DeviceUpdateRequest request) {
        return deviceManagementService.updateDevice(deviceId, request);
    }

    @DeleteMapping("/{deviceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequirePerm("device:delete")
    @OperateLog(module = AuditModule.DEVICE, action = "删除设备")
    public void delete(@PathVariable String deviceId,
                       @RequestParam(defaultValue = "false") boolean cascade) {
        deviceManagementService.deleteDevice(deviceId, cascade);
    }
}
