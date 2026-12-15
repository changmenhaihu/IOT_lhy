package org.lhy.iotplatform.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.dto.management.CollectionTaskRequest;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/devices/{deviceId}/tasks")
@RequiredArgsConstructor
public class CollectionTaskController {

    private final DeviceManagementService deviceManagementService;

    @GetMapping
    public List<CollectionTask> list(@PathVariable String deviceId) {
        return deviceManagementService.listTasks(deviceId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CollectionTask create(@PathVariable String deviceId,
                                 @Valid @RequestBody CollectionTaskRequest request) {
        return deviceManagementService.createTask(deviceId, request);
    }

    @PutMapping("/{taskId}")
    public CollectionTask update(@PathVariable String deviceId,
                                 @PathVariable Long taskId,
                                 @Valid @RequestBody CollectionTaskRequest request) {
        return deviceManagementService.updateTask(deviceId, taskId, request);
    }

    @DeleteMapping("/{taskId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String deviceId, @PathVariable Long taskId) {
        deviceManagementService.deleteTask(deviceId, taskId);
    }
}
