package org.lhy.iotplatform.service;

import org.lhy.iotplatform.dto.management.CollectionTaskRequest;
import org.lhy.iotplatform.dto.management.DeviceCreateRequest;
import org.lhy.iotplatform.dto.management.DevicePointCreateRequest;
import org.lhy.iotplatform.dto.management.DevicePointUpdateRequest;
import org.lhy.iotplatform.dto.management.DeviceUpdateRequest;
import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.entity.CollectionTask;
import org.lhy.iotplatform.entity.Device;
import org.lhy.iotplatform.entity.DevicePoint;

import java.util.List;

public interface DeviceManagementService {

    List<Device> listDevices();

    PageResult<Device> pageDevices(PageRequest request);

    Device getDevice(String deviceId);

    Device createDevice(DeviceCreateRequest request);

    Device updateDevice(String deviceId, DeviceUpdateRequest request);

    void deleteDevice(String deviceId, boolean cascade);

    List<DevicePoint> listPoints(String deviceId);

    PageResult<DevicePoint> pagePoints(String deviceId, PageRequest request);

    DevicePoint getPoint(String deviceId, String pointKey);

    DevicePoint createPoint(String deviceId, DevicePointCreateRequest request);

    DevicePoint updatePoint(String deviceId, String pointKey, DevicePointUpdateRequest request);

    void deletePoint(String deviceId, String pointKey);

    List<CollectionTask> listTasks(String deviceId);

    PageResult<CollectionTask> pageTasks(String deviceId, PageRequest request);

    CollectionTask createTask(String deviceId, CollectionTaskRequest request);

    CollectionTask updateTask(String deviceId, Long taskId, CollectionTaskRequest request);

    void deleteTask(String deviceId, Long taskId);
}
