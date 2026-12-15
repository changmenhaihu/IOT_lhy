package org.lhy.iotplatform.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.dto.collector.CollectorConfigResponse;
import org.lhy.iotplatform.entity.CollectionTask;
import org.lhy.iotplatform.entity.Device;
import org.lhy.iotplatform.entity.DevicePoint;
import org.lhy.iotplatform.mapper.CollectionTaskMapper;
import org.lhy.iotplatform.mapper.DeviceMapper;
import org.lhy.iotplatform.mapper.DevicePointMapper;
import org.lhy.iotplatform.service.CollectorConfigService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CollectorConfigServiceImpl implements CollectorConfigService {

    private final DeviceMapper deviceMapper;
    private final DevicePointMapper devicePointMapper;
    private final CollectionTaskMapper collectionTaskMapper;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(readOnly = true)
    public CollectorConfigResponse getSnapshot() {
        List<Device> devices = deviceMapper.selectList(
                new LambdaQueryWrapper<Device>()
                        .eq(Device::getEnabled, true)
                        .orderByAsc(Device::getDeviceId));

        if (devices.isEmpty()) {
            List<CollectorConfigResponse.DeviceConfig> empty = List.of();
            return new CollectorConfigResponse(hash(empty), Instant.now(), empty);
        }

        List<String> deviceIds = devices.stream().map(Device::getDeviceId).toList();

        Map<String, List<DevicePoint>> pointsByDevice = devicePointMapper.selectList(
                        new LambdaQueryWrapper<DevicePoint>()
                                .in(DevicePoint::getDeviceId, deviceIds)
                                .eq(DevicePoint::getEnabled, true)
                                .orderByAsc(DevicePoint::getRegisterAddress)
                                .orderByAsc(DevicePoint::getPointKey))
                .stream()
                .collect(Collectors.groupingBy(
                        DevicePoint::getDeviceId, LinkedHashMap::new, Collectors.toList()));

        Map<String, List<CollectionTask>> tasksByDevice = collectionTaskMapper.selectList(
                        new LambdaQueryWrapper<CollectionTask>()
                                .in(CollectionTask::getDeviceId, deviceIds)
                                .eq(CollectionTask::getEnabled, true)
                                .orderByAsc(CollectionTask::getId))
                .stream()
                .collect(Collectors.groupingBy(
                        CollectionTask::getDeviceId, LinkedHashMap::new, Collectors.toList()));

        List<CollectorConfigResponse.DeviceConfig> deviceConfigs = devices.stream()
                .map(device -> toDeviceConfig(
                        device,
                        pointsByDevice.getOrDefault(device.getDeviceId(), List.of()),
                        tasksByDevice.getOrDefault(device.getDeviceId(), List.of())))
                .toList();

        return new CollectorConfigResponse(hash(deviceConfigs), Instant.now(), deviceConfigs);
    }

    private CollectorConfigResponse.DeviceConfig toDeviceConfig(Device device,
                                                                List<DevicePoint> points,
                                                                List<CollectionTask> tasks) {
        List<CollectorConfigResponse.PointConfig> pointConfigs = points.stream()
                .map(point -> new CollectorConfigResponse.PointConfig(
                        point.getPointKey(),
                        point.getRegisterAddress(),
                        point.getRegisterCount(),
                        point.getDataType(),
                        point.getByteOrder(),
                        point.getScaleFactor(),
                        point.getValueOffset(),
                        Boolean.TRUE.equals(point.getWritable())))
                .toList();

        List<CollectorConfigResponse.TaskConfig> taskConfigs = tasks.stream()
                .map(task -> new CollectorConfigResponse.TaskConfig(
                        task.getId(),
                        task.getTaskName(),
                        task.getStartAddress(),
                        task.getRegisterCount(),
                        task.getPollIntervalMs()))
                .toList();

        return new CollectorConfigResponse.DeviceConfig(
                device.getDeviceId(),
                device.getProtocol(),
                device.getHost(),
                device.getPort(),
                device.getSlaveId(),
                pointConfigs,
                taskConfigs);
    }

    private String hash(Object snapshot) {
        try {
            byte[] json = objectMapper.writeValueAsBytes(snapshot);
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(json);
            return HexFormat.of().formatHex(digest).substring(0, 16);
        } catch (JsonProcessingException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("计算配置快照版本失败", e);
        }
    }
}
