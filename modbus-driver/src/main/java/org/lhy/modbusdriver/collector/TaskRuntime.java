package org.lhy.modbusdriver.collector;

import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse;

import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

public class TaskRuntime {

    private final long taskId;
    private final String taskName;
    private final CollectorConfigResponse.DeviceConfig device;
    private final CollectorConfigResponse.TaskConfig task;
    private final List<CollectorConfigResponse.PointConfig> points;
    private final String signature;
    private final long generation;
    private final ReentrantLock runLock = new ReentrantLock();
    private volatile boolean active = true;

    public TaskRuntime(long taskId,
                       String taskName,
                       CollectorConfigResponse.DeviceConfig device,
                       CollectorConfigResponse.TaskConfig task,
                       List<CollectorConfigResponse.PointConfig> points,
                       String signature,
                       long generation) {
        this.taskId = taskId;
        this.taskName = taskName;
        this.device = device;
        this.task = task;
        this.points = List.copyOf(points);
        this.signature = signature;
        this.generation = generation;
    }

    public long taskId() {
        return taskId;
    }

    public String taskName() {
        return taskName;
    }

    public CollectorConfigResponse.DeviceConfig device() {
        return device;
    }

    public CollectorConfigResponse.TaskConfig task() {
        return task;
    }

    public List<CollectorConfigResponse.PointConfig> points() {
        return points;
    }

    public String signature() {
        return signature;
    }

    public long generation() {
        return generation;
    }

    public boolean tryAcquire() {
        return runLock.tryLock();
    }

    public void release() {
        runLock.unlock();
    }

    public void deactivate() {
        active = false;
    }

    public boolean isActive() {
        return active;
    }
}
