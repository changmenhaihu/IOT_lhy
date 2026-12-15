package org.lhy.iotplatform.validation;

import org.lhy.iotplatform.entity.CollectionTask;
import org.lhy.iotplatform.entity.DevicePoint;

import java.util.List;

public final class TaskCoverageValidator {

    private static final int MAX_REGISTERS_PER_READ = 125;
    private static final long MAX_ADDRESS_EXCLUSIVE = 65536L;

    private TaskCoverageValidator() {
    }

    public static boolean isCovered(DevicePoint point, List<CollectionTask> tasks) {
        if (point == null || point.getRegisterAddress() == null || point.getRegisterCount() == null
                || point.getRegisterCount() <= 0 || tasks == null || tasks.isEmpty()) {
            return false;
        }
        long pointStart = point.getRegisterAddress();
        long pointEnd = pointStart + point.getRegisterCount();
        if (pointStart < 0 || pointEnd > MAX_ADDRESS_EXCLUSIVE) {
            return false;
        }

        for (CollectionTask task : tasks) {
            if (!validTask(task)) {
                continue;
            }
            long taskStart = task.getStartAddress();
            long taskEnd = taskStart + task.getRegisterCount();
            if (pointStart >= taskStart && pointEnd <= taskEnd) {
                return true;
            }
        }
        return false;
    }

    private static boolean validTask(CollectionTask task) {
        if (task == null || !Boolean.TRUE.equals(task.getEnabled())) {
            return false;
        }
        if (task.getId() == null || task.getId() <= 0) {
            return false;
        }
        if (task.getStartAddress() == null || task.getRegisterCount() == null
                || task.getPollIntervalMs() == null) {
            return false;
        }
        long endAddress = (long) task.getStartAddress() + task.getRegisterCount();
        return task.getStartAddress() >= 0
                && task.getRegisterCount() >= 1
                && task.getRegisterCount() <= MAX_REGISTERS_PER_READ
                && endAddress <= MAX_ADDRESS_EXCLUSIVE
                && task.getPollIntervalMs() >= 1;
    }
}
