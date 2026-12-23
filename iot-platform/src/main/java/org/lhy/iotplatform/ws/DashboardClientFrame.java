package org.lhy.iotplatform.ws;

import java.util.List;

/**
 * 客户端上行帧。
 * <p>{@code type} 取 auth / subscribe / unsubscribe / ping；
 * 过滤字段为 null 表示该维度不变，为空数组表示重置为「不过滤」。</p>
 */
public record DashboardClientFrame(
        String type,
        String token,
        List<String> deviceIds,
        List<String> types) {
}