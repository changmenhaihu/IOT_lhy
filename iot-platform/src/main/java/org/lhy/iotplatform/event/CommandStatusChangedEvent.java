package org.lhy.iotplatform.event;

import org.lhy.iotplatform.dto.command.CommandStatusResponse;

import java.time.LocalDateTime;

/**
 * 控制指令状态变更（受理、ACK、迟到 ACK、超时、取消、重试递增 attempt）。
 * <p>payload 复用 REST 指令状态 DTO，保证看板与查询接口口径一致。</p>
 */
public record CommandStatusChangedEvent(CommandStatusResponse command, LocalDateTime changedAt) {
}