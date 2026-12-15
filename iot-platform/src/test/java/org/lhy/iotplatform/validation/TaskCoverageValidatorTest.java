package org.lhy.iotplatform.validation;

import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.entity.CollectionTask;
import org.lhy.iotplatform.entity.DevicePoint;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaskCoverageValidatorTest {

    @Test
    void coversSingleRegisterPointInsideTaskAndAtBoundary() {
        CollectionTask task = task(1L, 0, 10, 1000, true);
        DevicePoint first = point(0, 1);

        assertTrue(TaskCoverageValidator.isCovered(point(0, 1), List.of(task)));
        assertTrue(TaskCoverageValidator.isCovered(point(5, 1), List.of(task)));
        assertTrue(TaskCoverageValidator.isCovered(first, List.of(task)));
        assertTrue(TaskCoverageValidator.isCovered(point(9, 1), List.of(task)));
        assertFalse(TaskCoverageValidator.isCovered(point(10, 1), List.of(task)));
    }

    @Test
    void requiresWholeMultiRegisterPointInsideTask() {
        CollectionTask task = task(1L, 0, 10, 1000, true);

        assertTrue(TaskCoverageValidator.isCovered(point(8, 2), List.of(task)));
        assertFalse(TaskCoverageValidator.isCovered(point(9, 2), List.of(task)));
        assertFalse(TaskCoverageValidator.isCovered(point(10, 2), List.of(task)));
    }

    @Test
    void ignoresDisabledTasks() {
        CollectionTask disabled = task(1L, 0, 10, 1000, false);

        assertFalse(TaskCoverageValidator.isCovered(point(0, 1), List.of(disabled)));
    }

    @Test
    void coveredWhenAnyTaskContainsPoint() {
        CollectionTask first = task(1L, 0, 10, 1000, true);
        CollectionTask second = task(2L, 20, 10, 1000, true);
        List<CollectionTask> tasks = List.of(first, second);

        assertTrue(TaskCoverageValidator.isCovered(point(25, 1), tasks));
        assertFalse(TaskCoverageValidator.isCovered(point(15, 1), tasks));
    }

    @Test
    void ignoresInvalidTasks() {
        DevicePoint point = point(8, 1);

        assertFalse(TaskCoverageValidator.isCovered(point,
                List.of(task(1L, 0, 126, 1000, true))));
        assertFalse(TaskCoverageValidator.isCovered(point,
                List.of(task(1L, 0, 10, 0, true))));
        assertFalse(TaskCoverageValidator.isCovered(point,
                List.of(task(1L, 0, 10, null, true))));
        assertFalse(TaskCoverageValidator.isCovered(point,
                List.of(task(1L, -1, 10, 1000, true))));
        assertFalse(TaskCoverageValidator.isCovered(point,
                List.of(task(1L, 65530, 10, 1000, true))));
        assertFalse(TaskCoverageValidator.isCovered(point,
                List.of(task(0L, 0, 10, 1000, true))));
    }

    @Test
    void acceptsValidTaskAtAddressUpperBoundary() {
        CollectionTask task = task(1L, 65530, 6, 1, true);

        assertTrue(TaskCoverageValidator.isCovered(point(65535, 1), List.of(task)));
    }

    @Test
    void rejectsInvalidInputs() {
        CollectionTask task = task(1L, 0, 10, 1000, true);

        assertFalse(TaskCoverageValidator.isCovered(null, List.of(task)));
        assertFalse(TaskCoverageValidator.isCovered(point(0, 1), null));
        assertFalse(TaskCoverageValidator.isCovered(point(0, 1), List.of()));
        assertFalse(TaskCoverageValidator.isCovered(point(-1, 1), List.of(task)));
        assertFalse(TaskCoverageValidator.isCovered(point(0, 0), List.of(task)));
        assertFalse(TaskCoverageValidator.isCovered(point(65535, 2), List.of(task)));

        DevicePoint nullAddress = new DevicePoint();
        nullAddress.setRegisterCount(1);
        assertFalse(TaskCoverageValidator.isCovered(nullAddress, List.of(task)));
    }

    @Test
    void ignoresNullTaskElement() {
        CollectionTask task = task(1L, 0, 10, 1000, true);
        java.util.List<CollectionTask> tasks = new java.util.ArrayList<>();
        tasks.add(null);
        tasks.add(task);

        assertTrue(TaskCoverageValidator.isCovered(point(0, 1), tasks));
    }

    private static DevicePoint point(int address, int count) {
        DevicePoint point = new DevicePoint();
        point.setRegisterAddress(address);
        point.setRegisterCount(count);
        return point;
    }

    private static CollectionTask task(Long id, int startAddress, int registerCount,
                                       Integer pollIntervalMs, boolean enabled) {
        CollectionTask task = new CollectionTask();
        task.setId(id);
        task.setStartAddress(startAddress);
        task.setRegisterCount(registerCount);
        task.setPollIntervalMs(pollIntervalMs);
        task.setEnabled(enabled);
        return task;
    }
}
