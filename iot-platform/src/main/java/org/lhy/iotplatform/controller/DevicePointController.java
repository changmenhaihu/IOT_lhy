package org.lhy.iotplatform.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.annotation.OperateLog;
import org.lhy.iotplatform.annotation.RequirePerm;
import org.lhy.iotplatform.audit.AuditModule;
import org.lhy.iotplatform.dto.management.DevicePointCreateRequest;
import org.lhy.iotplatform.dto.management.DevicePointUpdateRequest;
import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.entity.DevicePoint;
import org.lhy.iotplatform.service.DeviceManagementService;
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
@RequestMapping("/api/devices/{deviceId}/points")
@RequiredArgsConstructor
public class DevicePointController {

    private final DeviceManagementService deviceManagementService;

    @GetMapping
    @RequirePerm("point:view")
    public PageResult<DevicePoint> list(@PathVariable String deviceId,
                                        @RequestParam(defaultValue = "1") long page,
                                        @RequestParam(defaultValue = "20") long size) {
        return deviceManagementService.pagePoints(deviceId, PageRequest.of(page, size));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePerm("point:add")
    @OperateLog(module = AuditModule.POINT, action = "创建点位")
    public DevicePoint create(@PathVariable String deviceId,
                              @Valid @RequestBody DevicePointCreateRequest request) {
        return deviceManagementService.createPoint(deviceId, request);
    }

    @PutMapping("/{pointKey}")
    @RequirePerm("point:update")
    @OperateLog(module = AuditModule.POINT, action = "修改点位")
    public DevicePoint update(@PathVariable String deviceId,
                              @PathVariable String pointKey,
                              @Valid @RequestBody DevicePointUpdateRequest request) {
        return deviceManagementService.updatePoint(deviceId, pointKey, request);
    }

    @DeleteMapping("/{pointKey}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequirePerm("point:delete")
    @OperateLog(module = AuditModule.POINT, action = "删除点位")
    public void delete(@PathVariable String deviceId, @PathVariable String pointKey) {
        deviceManagementService.deletePoint(deviceId, pointKey);
    }
}
