package org.lhy.iotplatform.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 死信重放策略。
 * <p>
 * {@code maxReplayAttempts} 是防死信循环的熔断阈值：人工重放累计达到该次数仍失败，
 * 死信转为 ABANDONED 终态，后续重放请求一律拒绝，只能人工排查后另行处理。
 */
@Data
@ConfigurationProperties(prefix = "iot.dead-letter")
public class DeadLetterProperties {

    /** 单条死信允许的人工重放次数上限，达到后熔断为 ABANDONED。 */
    private int maxReplayAttempts = 5;

    /** 批量重放默认条数。 */
    private int replayBatchLimit = 50;

    /** 批量重放条数硬上限，防止一次请求长时间占用入库连接。 */
    private int maxReplayBatchLimit = 200;
}