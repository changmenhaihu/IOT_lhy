package org.lhy.iotplatform.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.annotation.OperateLog;
import org.lhy.iotplatform.annotation.RequirePerm;
import org.lhy.iotplatform.audit.AuditModule;
import org.lhy.iotplatform.dto.management.CollectionTaskRequest;
import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.entity.CollectionTask;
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
@RequestMapping("/api/devices/{deviceId}/tasks")
@RequiredArgsConstructor
public class CollectionTaskController {

    private final DeviceManagementService deviceManagementService;

    @GetMapping
    @RequirePerm("task:view")
    public PageResult<CollectionTask> list(@PathVariable String deviceId,
                                           @RequestParam(defaultValue = "1") long page,
                                           @RequestParam(defaultValue = "20") long size) {
        return deviceManagementService.pageTasks(deviceId, PageRequest.of(page, size));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePerm("task:add")
    @OperateLog(module = AuditModule.TASK, action = "创建采集任务")
    public CollectionTask create(@PathVariable String deviceId,
                                 @Valid @RequestBody CollectionTaskRequest request) {
        return deviceManagementService.createTask(deviceId, request);
    }

    @PutMapping("/{taskId}")
    @RequirePerm("task:update")
    @OperateLog(module = AuditModule.TASK, action = "修改采集任务")
    public CollectionTask update(@PathVariable String deviceId,
                                 @PathVariable Long taskId,
                                 @Valid @RequestBody CollectionTaskRequest request) {
        return deviceManagementService.updateTask(deviceId, taskId, request);
    }

    @DeleteMapping("/{taskId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequirePerm("task:delete")
    @OperateLog(module = AuditModule.TASK, action = "删除采集任务")
    public void delete(@PathVariable String deviceId, @PathVariable Long taskId) {
        deviceManagementService.deleteTask(deviceId, taskId);
    }
}
