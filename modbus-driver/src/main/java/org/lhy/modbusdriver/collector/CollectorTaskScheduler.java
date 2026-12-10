package org.lhy.modbusdriver.collector;

import lombok.extern.slf4j.Slf4j;
import org.lhy.modbusdriver.config.CollectorProperties;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
@Component
public class CollectorTaskScheduler {

    private final ScheduledThreadPoolExecutor executor;
    private final long shutdownJoinTimeoutMs;
    private final Map<Long, ScheduledFuture<?>> futures = new ConcurrentHashMap<>();
    private volatile boolean closed;

    public CollectorTaskScheduler(CollectorProperties properties) {
        this.shutdownJoinTimeoutMs = properties.getShutdownJoinTimeoutMs();
        int poolSize = Math.max(1, properties.getSchedulerPoolSize());
        AtomicInteger threadNumber = new AtomicInteger();
        this.executor = new ScheduledThreadPoolExecutor(poolSize, runnable -> {
            Thread thread = new Thread(runnable, "collector-task-" + threadNumber.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
        this.executor.setRemoveOnCancelPolicy(true);
    }

    public void schedule(TaskRuntime runtime, Runnable task) {
        if (closed) {
            return;
        }
        cancel(runtime.taskId());
        long interval = Math.max(1, runtime.task().pollIntervalMs());
        ScheduledFuture<?> future = executor.scheduleWithFixedDelay(() -> {
            try {
                task.run();
            } catch (Throwable t) {
                log.error("任务执行异常 taskId={} taskName={}", runtime.taskId(), runtime.taskName(), t);
            }
        }, 0, interval, TimeUnit.MILLISECONDS);
        futures.put(runtime.taskId(), future);
        log.info("任务已调度 taskId={} taskName={} device={} intervalMs={} points={}",
                runtime.taskId(), runtime.taskName(), runtime.device().deviceId(), interval, runtime.points().size());
    }

    public void cancel(long taskId) {
        ScheduledFuture<?> future = futures.remove(taskId);
        if (future != null) {
            future.cancel(false);
            log.info("任务已取消 taskId={}", taskId);
        }
    }

    public void shutdown() {
        if (closed) {
            return;
        }
        closed = true;
        futures.clear();
        executor.shutdown();
        try {
            if (!executor.awaitTermination(Math.max(1, shutdownJoinTimeoutMs), TimeUnit.MILLISECONDS)) {
                List<Runnable> dropped = executor.shutdownNow();
                log.warn("调度线程池未在 {} ms 内退出，已强制停止，丢弃 {} 个任务",
                        shutdownJoinTimeoutMs, dropped.size());
            } else {
                log.info("调度线程池已停止");
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
