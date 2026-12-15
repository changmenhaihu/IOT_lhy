package org.lhy.modbusdriver.collector;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.DeviceConfig;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.PointConfig;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.TaskConfig;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class TaskRegistry {

    private static final int MAX_REGISTERS_PER_READ = 125;

    private final CollectorTaskScheduler scheduler;
    private final CollectorTaskExecutor taskExecutor;
    private final DeviceConnectionManager connectionManager;

    private volatile Map<Long, TaskRuntime> tasks = Map.of();
    private final Object applyLock = new Object();
    private volatile String version;
    private long generationSequence;

    public void apply(CollectorConfigResponse snapshot) {
        if (snapshot == null) {
            log.warn("采集配置快照为空，忽略本次刷新");
            return;
        }

        synchronized (applyLock) {
            String newVersion = snapshot.version();
            if (newVersion != null && newVersion.equals(version)) {
                pruneIdleConnections();
                log.debug("采集配置未变化 version={}", version);
                return;
            }

            List<DeviceConfig> devices = snapshot.devices() == null ? List.of() : snapshot.devices();
            Map<Long, TaskRuntime> previous = new HashMap<>(tasks);
            Map<Long, TaskRuntime> next = new LinkedHashMap<>();
            int skipped = 0;

            for (DeviceConfig device : devices) {
                if (!validDevice(device)) {
                    skipped++;
                    continue;
                }
                List<TaskConfig> taskConfigs = device.tasks() == null ? List.of() : device.tasks();
                List<PointConfig> devicePoints = device.points() == null ? List.of() : device.points();

                for (TaskConfig task : taskConfigs) {
                    if (!validTask(task)) {
                        log.warn("任务配置无效，跳过 device={} taskId={}",
                                device.deviceId(), task == null ? null : task.taskId());
                        skipped++;
                        continue;
                    }

                    List<PointConfig> points = new ArrayList<>();
                    for (PointConfig point : devicePoints) {
                        if (point == null || !inside(point, task)) {
                            continue;
                        }
                        if (!PointDecoder.supports(point)) {
                            log.warn("点位配置无效，跳过 device={} task={} point={}",
                                    device.deviceId(), task.taskName(), point.pointKey());
                            continue;
                        }
                        points.add(point);
                    }
                    if (points.isEmpty()) {
                        log.warn("任务没有有效点位，跳过调度 device={} taskId={} taskName={}",
                                device.deviceId(), task.taskId(), task.taskName());
                        skipped++;
                        continue;
                    }

                    String taskName = task.taskName() == null || task.taskName().isBlank()
                            ? "task-" + task.taskId()
                            : task.taskName();
                    String signature = signature(device, task, points);
                    TaskRuntime existing = previous.get(task.taskId());
                    if (existing != null && existing.signature().equals(signature)) {
                        next.put(task.taskId(), existing);
                    } else {
                        next.put(task.taskId(), new TaskRuntime(
                                task.taskId(), taskName, device, task, points,
                                signature, ++generationSequence));
                    }
                }
            }

            for (Map.Entry<Long, TaskRuntime> entry : previous.entrySet()) {
                TaskRuntime old = entry.getValue();
                if (next.get(entry.getKey()) != old) {
                    old.deactivate();
                    scheduler.cancel(old.taskId());
                }
            }

            tasks = Map.copyOf(next);
            version = newVersion;

            for (TaskRuntime runtime : next.values()) {
                if (previous.get(runtime.taskId()) != runtime) {
                    scheduler.schedule(runtime, () -> taskExecutor.execute(runtime));
                }
            }

            pruneIdleConnections();
            log.info("应用采集配置 version={} devices={} tasks={} skipped={}",
                    newVersion, devices.size(), next.size(), skipped);
        }
    }

    public PointBinding findPoint(String deviceId, String pointKey) {
        if (deviceId == null || pointKey == null) {
            return null;
        }
        return tasks.values().stream()
                .filter(TaskRuntime::isActive)
                .filter(runtime -> runtime.device().deviceId().equals(deviceId))
                .flatMap(runtime -> runtime.points().stream()
                        .filter(point -> point.pointKey().equals(pointKey))
                        .map(point -> new PointBinding(runtime, point)))
                .min(Comparator.comparingLong(binding -> binding.task().taskId()))
                .orElse(null);
    }

    private void pruneIdleConnections() {
        Set<String> activeDeviceIds = tasks.values().stream()
                .map(runtime -> runtime.device().deviceId())
                .collect(Collectors.toSet());
        connectionManager.prune(activeDeviceIds);
    }

    private boolean validDevice(DeviceConfig device) {
        if (device == null || device.deviceId() == null || device.deviceId().isBlank()) {
            log.warn("设备配置缺少 deviceId，跳过");
            return false;
        }
        if (!"MODBUS_TCP".equalsIgnoreCase(device.protocol())) {
            log.warn("设备 {} 协议 {} 暂不支持，跳过", device.deviceId(), device.protocol());
            return false;
        }
        if (device.host() == null || device.host().isBlank()
                || device.port() < 1 || device.port() > 65535
                || device.slaveId() < 0 || device.slaveId() > 255) {
            log.warn("设备 {} 连接参数无效，跳过", device.deviceId());
            return false;
        }
        return true;
    }

    private boolean validTask(TaskConfig task) {
        if (task == null || task.taskId() <= 0) {
            return false;
        }
        long endAddress = (long) task.startAddress() + task.registerCount();
        if (task.startAddress() < 0
                || task.registerCount() < 1
                || task.registerCount() > MAX_REGISTERS_PER_READ
                || endAddress > 65536) {
            return false;
        }
        return task.pollIntervalMs() >= 1;
    }

    private boolean inside(PointConfig point, TaskConfig task) {
        long taskEnd = (long) task.startAddress() + task.registerCount();
        long pointEnd = (long) point.registerAddress() + point.registerCount();
        return point.registerAddress() >= task.startAddress()
                && point.registerCount() > 0
                && pointEnd <= taskEnd;
    }

    private String signature(DeviceConfig device, TaskConfig task, List<PointConfig> points) {
        StringBuilder builder = new StringBuilder()
                .append(device.deviceId()).append('|')
                .append(device.protocol()).append('|')
                .append(device.host()).append('|')
                .append(device.port()).append('|')
                .append(device.slaveId()).append('|')
                .append(task.taskId()).append('|')
                .append(task.taskName()).append('|')
                .append(task.startAddress()).append('|')
                .append(task.registerCount()).append('|')
                .append(task.pollIntervalMs());

        for (PointConfig point : points) {
            builder.append('|').append(point.pointKey()).append(':')
                    .append(point.registerAddress()).append(',')
                    .append(point.registerCount()).append(',')
                    .append(point.dataType()).append(',')
                    .append(point.byteOrder()).append(',')
                    .append(point.scaleFactor()).append(',')
                    .append(point.valueOffset()).append(',')
                    .append(point.writable());
        }
        return builder.toString();
    }

    public record PointBinding(TaskRuntime task, PointConfig point) {
    }
}
