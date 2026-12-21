package org.lhy.iotplatform.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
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
import org.lhy.iotplatform.exception.ApiException;
import org.lhy.iotplatform.event.DeviceConfigChangedEvent;
import org.lhy.iotplatform.mapper.CollectionTaskMapper;
import org.lhy.iotplatform.mapper.DeviceMapper;
import org.lhy.iotplatform.mapper.DevicePointMapper;
import org.lhy.iotplatform.service.DeviceManagementService;
import org.lhy.iotplatform.service.DeviceStatusService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class DeviceManagementServiceImpl implements DeviceManagementService {

    private static final String DEFAULT_PROTOCOL = "MODBUS_TCP";
    private static final Set<String> SUPPORTED_PROTOCOLS = Set.of(DEFAULT_PROTOCOL);
    private static final String DEFAULT_DATA_TYPE = "UINT16";
    private static final Set<String> SUPPORTED_DATA_TYPES =
            Set.of("UINT16", "INT16", "UINT32", "INT32", "FLOAT32");
    private static final Set<String> THIRTY_TWO_BIT_TYPES = Set.of("UINT32", "INT32", "FLOAT32");
    private static final String DEFAULT_BYTE_ORDER = "ABCD";
    private static final Set<String> SUPPORTED_BYTE_ORDERS = Set.of("ABCD", "CDAB", "BADC", "DCBA");
    private static final int DEFAULT_PORT = 502;
    private static final int DEFAULT_SLAVE_ID = 1;
    private static final int DEFAULT_POLL_INTERVAL_MS = 5000;

    private final DeviceMapper deviceMapper;
    private final DevicePointMapper devicePointMapper;
    private final CollectionTaskMapper collectionTaskMapper;
    private final DeviceStatusService deviceStatusService;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    public List<Device> listDevices() {
        return deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .orderByAsc(Device::getDeviceId));
    }

    @Override
    public PageResult<Device> pageDevices(PageRequest request) {
        Page<Device> page = deviceMapper.selectPage(
                new Page<>(request.page(), request.size()),
                new LambdaQueryWrapper<Device>().orderByAsc(Device::getDeviceId));
        return new PageResult<>(page.getRecords(), page.getTotal(), page.getCurrent(), page.getSize());
    }

    @Override
    public Device getDevice(String deviceId) {
        return requireDevice(deviceId);
    }

    @Override
    @Transactional
    public Device createDevice(DeviceCreateRequest request) {
        String deviceId = request.deviceId().trim();
        if (deviceMapper.selectCount(new LambdaQueryWrapper<Device>()
                .eq(Device::getDeviceId, deviceId)) > 0) {
            throw ApiException.conflict("设备编号已存在: " + deviceId);
        }

        Device device = new Device();
        device.setDeviceId(deviceId);
        applyDeviceFields(device, request.deviceName(), request.protocol(), request.host(),
                request.port(), request.slaveId(), request.enabled(), request.description());
        try {
            deviceMapper.insert(device);
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("设备编号已存在: " + deviceId);
        }
        if (!Boolean.TRUE.equals(device.getEnabled())) {
            deviceStatusService.markDisabled(deviceId, null);
        }
        Device saved = reloadDevice(device);
        publishConfigChanged();
        return saved;
    }

    @Override
    @Transactional
    public Device updateDevice(String deviceId, DeviceUpdateRequest request) {
        Device device = requireDevice(deviceId);
        applyDeviceFields(device, request.deviceName(), request.protocol(), request.host(),
                request.port(), request.slaveId(), request.enabled(), request.description());
        device.setCreatedAt(null);
        device.setUpdatedAt(null);
        clearStatusFields(device);
        deviceMapper.updateById(device);
        if (!Boolean.TRUE.equals(device.getEnabled())) {
            deviceStatusService.markDisabled(deviceId, null);
        }
        Device saved = reloadDevice(device);
        publishConfigChanged();
        return saved;
    }

    private void clearStatusFields(Device device) {
        device.setOnline(null);
        device.setReachable(null);
        device.setLastHeartbeatAt(null);
        device.setLastCollectSuccessAt(null);
        device.setOfflineAt(null);
        device.setOfflineReason(null);
        device.setCollectorId(null);
    }

    @Override
    @Transactional
    public void deleteDevice(String deviceId, boolean cascade) {
        Device device = requireDevice(deviceId);
        long pointCount = devicePointMapper.selectCount(new LambdaQueryWrapper<DevicePoint>()
                .eq(DevicePoint::getDeviceId, deviceId));
        long taskCount = collectionTaskMapper.selectCount(new LambdaQueryWrapper<CollectionTask>()
                .eq(CollectionTask::getDeviceId, deviceId));

        if (!cascade && (pointCount > 0 || taskCount > 0)) {
            throw ApiException.conflict("设备仍有点位 " + pointCount + " 个、采集任务 " + taskCount
                    + " 个，使用 cascade=true 级联删除");
        }

        if (pointCount > 0) {
            devicePointMapper.delete(new LambdaQueryWrapper<DevicePoint>()
                    .eq(DevicePoint::getDeviceId, deviceId));
        }
        if (taskCount > 0) {
            collectionTaskMapper.delete(new LambdaQueryWrapper<CollectionTask>()
                    .eq(CollectionTask::getDeviceId, deviceId));
        }
        deviceMapper.deleteById(device.getId());
        publishConfigChanged();
    }

    @Override
    public List<DevicePoint> listPoints(String deviceId) {
        requireDevice(deviceId);
        return devicePointMapper.selectList(new LambdaQueryWrapper<DevicePoint>()
                .eq(DevicePoint::getDeviceId, deviceId)
                .orderByAsc(DevicePoint::getRegisterAddress)
                .orderByAsc(DevicePoint::getPointKey));
    }

    @Override
    public PageResult<DevicePoint> pagePoints(String deviceId, PageRequest request) {
        requireDevice(deviceId);
        Page<DevicePoint> page = devicePointMapper.selectPage(
                new Page<>(request.page(), request.size()),
                new LambdaQueryWrapper<DevicePoint>()
                        .eq(DevicePoint::getDeviceId, deviceId)
                        .orderByAsc(DevicePoint::getRegisterAddress)
                        .orderByAsc(DevicePoint::getPointKey));
        return new PageResult<>(page.getRecords(), page.getTotal(), page.getCurrent(), page.getSize());
    }

    @Override
    public DevicePoint getPoint(String deviceId, String pointKey) {
        requireDevice(deviceId);
        return requirePoint(deviceId, pointKey);
    }

    @Override
    @Transactional
    public DevicePoint createPoint(String deviceId, DevicePointCreateRequest request) {
        requireDevice(deviceId);
        String pointKey = request.pointKey().trim();
        if (devicePointMapper.selectCount(new LambdaQueryWrapper<DevicePoint>()
                .eq(DevicePoint::getDeviceId, deviceId)
                .eq(DevicePoint::getPointKey, pointKey)) > 0) {
            throw ApiException.conflict("设备 " + deviceId + " 下点位已存在: " + pointKey);
        }

        DevicePoint point = new DevicePoint();
        point.setDeviceId(deviceId);
        point.setPointKey(pointKey);
        applyPointFields(point, request.pointName(), request.registerAddress(), request.registerCount(),
                request.dataType(), request.byteOrder(), request.scaleFactor(), request.valueOffset(),
                request.unit(), request.writable(), request.enabled());
        try {
            devicePointMapper.insert(point);
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("设备 " + deviceId + " 下点位已存在: " + pointKey);
        }
        DevicePoint saved = reloadPoint(point);
        publishConfigChanged();
        return saved;
    }

    @Override
    @Transactional
    public DevicePoint updatePoint(String deviceId, String pointKey, DevicePointUpdateRequest request) {
        requireDevice(deviceId);
        DevicePoint point = requirePoint(deviceId, pointKey);
        applyPointFields(point, request.pointName(), request.registerAddress(), request.registerCount(),
                request.dataType(), request.byteOrder(), request.scaleFactor(), request.valueOffset(),
                request.unit(), request.writable(), request.enabled());
        point.setCreatedAt(null);
        point.setUpdatedAt(null);
        devicePointMapper.updateById(point);
        DevicePoint saved = reloadPoint(point);
        publishConfigChanged();
        return saved;
    }

    @Override
    @Transactional
    public void deletePoint(String deviceId, String pointKey) {
        requireDevice(deviceId);
        DevicePoint point = requirePoint(deviceId, pointKey);
        devicePointMapper.deleteById(point.getId());
        publishConfigChanged();
    }

    @Override
    public List<CollectionTask> listTasks(String deviceId) {
        requireDevice(deviceId);
        return collectionTaskMapper.selectList(new LambdaQueryWrapper<CollectionTask>()
                .eq(CollectionTask::getDeviceId, deviceId)
                .orderByAsc(CollectionTask::getId));
    }

    @Override
    public PageResult<CollectionTask> pageTasks(String deviceId, PageRequest request) {
        requireDevice(deviceId);
        Page<CollectionTask> page = collectionTaskMapper.selectPage(
                new Page<>(request.page(), request.size()),
                new LambdaQueryWrapper<CollectionTask>()
                        .eq(CollectionTask::getDeviceId, deviceId)
                        .orderByAsc(CollectionTask::getId));
        return new PageResult<>(page.getRecords(), page.getTotal(), page.getCurrent(), page.getSize());
    }

    @Override
    @Transactional
    public CollectionTask createTask(String deviceId, CollectionTaskRequest request) {
        requireDevice(deviceId);
        String taskName = request.taskName().trim();
        if (collectionTaskMapper.selectCount(new LambdaQueryWrapper<CollectionTask>()
                .eq(CollectionTask::getDeviceId, deviceId)
                .eq(CollectionTask::getTaskName, taskName)) > 0) {
            throw ApiException.conflict("设备 " + deviceId + " 下采集任务已存在: " + taskName);
        }

        CollectionTask task = new CollectionTask();
        task.setDeviceId(deviceId);
        applyTaskFields(task, request);
        try {
            collectionTaskMapper.insert(task);
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("设备 " + deviceId + " 下采集任务已存在: " + taskName);
        }
        return reloadTask(task);
    }

    @Override
    @Transactional
    public CollectionTask updateTask(String deviceId, Long taskId, CollectionTaskRequest request) {
        requireDevice(deviceId);
        CollectionTask task = requireTask(deviceId, taskId);
        String taskName = request.taskName().trim();
        if (collectionTaskMapper.selectCount(new LambdaQueryWrapper<CollectionTask>()
                .eq(CollectionTask::getDeviceId, deviceId)
                .eq(CollectionTask::getTaskName, taskName)
                .ne(CollectionTask::getId, taskId)) > 0) {
            throw ApiException.conflict("设备 " + deviceId + " 下采集任务已存在: " + taskName);
        }

        applyTaskFields(task, request);
        task.setCreatedAt(null);
        task.setUpdatedAt(null);
        try {
            collectionTaskMapper.updateById(task);
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("设备 " + deviceId + " 下采集任务已存在: " + taskName);
        }
        return reloadTask(task);
    }

    @Override
    @Transactional
    public void deleteTask(String deviceId, Long taskId) {
        requireDevice(deviceId);
        CollectionTask task = requireTask(deviceId, taskId);
        collectionTaskMapper.deleteById(task.getId());
    }

    private void applyDeviceFields(Device device, String deviceName, String protocol, String host,
                                   Integer port, Integer slaveId, Boolean enabled, String description) {
        device.setDeviceName(deviceName.trim());
        device.setProtocol(normalizeProtocol(protocol));
        device.setHost(host.trim());
        device.setPort(port == null ? DEFAULT_PORT : port);
        device.setSlaveId(slaveId == null ? DEFAULT_SLAVE_ID : slaveId);
        device.setEnabled(enabled == null || enabled);
        device.setDescription(trimToNull(description));
    }

    private void applyPointFields(DevicePoint point, String pointName, Integer registerAddress,
                                  Integer registerCount, String dataType, String byteOrder,
                                  BigDecimal scaleFactor, BigDecimal valueOffset, String unit,
                                  Boolean writable, Boolean enabled) {
        String normalizedDataType = normalizeDataType(dataType);
        int expectedCount = THIRTY_TWO_BIT_TYPES.contains(normalizedDataType) ? 2 : 1;
        int count = registerCount == null ? expectedCount : registerCount;
        if (count != expectedCount) {
            throw ApiException.badRequest("数据类型 " + normalizedDataType + " 需要 "
                    + expectedCount + " 个寄存器");
        }
        long endAddress = (long) registerAddress + count;
        if (registerAddress < 0 || endAddress > 65536) {
            throw ApiException.badRequest("点位寄存器范围超出 0-65535");
        }

        point.setPointName(pointName.trim());
        point.setRegisterAddress(registerAddress);
        point.setRegisterCount(count);
        point.setDataType(normalizedDataType);
        point.setByteOrder(normalizeByteOrder(byteOrder));
        point.setScaleFactor(scaleFactor == null ? BigDecimal.ONE : scaleFactor);
        point.setValueOffset(valueOffset == null ? BigDecimal.ZERO : valueOffset);
        point.setUnit(trimToNull(unit));
        point.setWritable(writable != null && writable);
        point.setEnabled(enabled == null || enabled);
    }

    private void applyTaskFields(CollectionTask task, CollectionTaskRequest request) {
        long endAddress = (long) request.startAddress() + request.registerCount();
        if (endAddress > 65536) {
            throw ApiException.badRequest("任务读取范围超出 0-65535");
        }
        task.setTaskName(request.taskName().trim());
        task.setStartAddress(request.startAddress());
        task.setRegisterCount(request.registerCount());
        task.setPollIntervalMs(request.pollIntervalMs() == null
                ? DEFAULT_POLL_INTERVAL_MS : request.pollIntervalMs());
        task.setEnabled(request.enabled() == null || request.enabled());
        task.setDescription(trimToNull(request.description()));
    }

    private String normalizeProtocol(String protocol) {
        String normalized = protocol == null || protocol.isBlank()
                ? DEFAULT_PROTOCOL : protocol.trim().toUpperCase(Locale.ROOT);
        if (!SUPPORTED_PROTOCOLS.contains(normalized)) {
            throw ApiException.badRequest("暂不支持协议: " + normalized);
        }
        return normalized;
    }

    private String normalizeDataType(String dataType) {
        String normalized = dataType == null || dataType.isBlank()
                ? DEFAULT_DATA_TYPE : dataType.trim().toUpperCase(Locale.ROOT);
        if (!SUPPORTED_DATA_TYPES.contains(normalized)) {
            throw ApiException.badRequest("不支持的数据类型: " + normalized);
        }
        return normalized;
    }

    private String normalizeByteOrder(String byteOrder) {
        String normalized = byteOrder == null || byteOrder.isBlank()
                ? DEFAULT_BYTE_ORDER : byteOrder.trim().toUpperCase(Locale.ROOT);
        if (!SUPPORTED_BYTE_ORDERS.contains(normalized)) {
            throw ApiException.badRequest("不支持的字节序: " + normalized);
        }
        return normalized;
    }

    private Device requireDevice(String deviceId) {
        Device device = deviceMapper.selectOne(new LambdaQueryWrapper<Device>()
                .eq(Device::getDeviceId, deviceId));
        if (device == null) {
            throw ApiException.notFound("设备不存在: " + deviceId);
        }
        return device;
    }

    private DevicePoint requirePoint(String deviceId, String pointKey) {
        DevicePoint point = devicePointMapper.selectOne(new LambdaQueryWrapper<DevicePoint>()
                .eq(DevicePoint::getDeviceId, deviceId)
                .eq(DevicePoint::getPointKey, pointKey));
        if (point == null) {
            throw ApiException.notFound("点位不存在: " + deviceId + "/" + pointKey);
        }
        return point;
    }

    private CollectionTask requireTask(String deviceId, Long taskId) {
        CollectionTask task = collectionTaskMapper.selectOne(new LambdaQueryWrapper<CollectionTask>()
                .eq(CollectionTask::getId, taskId)
                .eq(CollectionTask::getDeviceId, deviceId));
        if (task == null) {
            throw ApiException.notFound("采集任务不存在: " + taskId);
        }
        return task;
    }

    private Device reloadDevice(Device device) {
        Device saved = deviceMapper.selectById(device.getId());
        return saved == null ? device : saved;
    }

    private DevicePoint reloadPoint(DevicePoint point) {
        DevicePoint saved = devicePointMapper.selectById(point.getId());
        return saved == null ? point : saved;
    }

    private CollectionTask reloadTask(CollectionTask task) {
        CollectionTask saved = collectionTaskMapper.selectById(task.getId());
        return saved == null ? task : saved;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private void publishConfigChanged() {
        eventPublisher.publishEvent(new DeviceConfigChangedEvent());
    }
}
