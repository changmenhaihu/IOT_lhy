package org.lhy.iotplatform.event;

import org.lhy.iotplatform.entity.DeviceData;

import java.util.List;

/**
 * 一批数据已成功入库（含逐条降级中成功的部分），用于看板实时推送。
 * <p>只在写入成功后发布，保证看板与库内数据一致；重复数据由入库幂等吸收。</p>
 */
public record RealtimeDataEvent(List<DeviceData> items) {

    public RealtimeDataEvent {
        items = items == null ? List.of() : List.copyOf(items);
    }
}