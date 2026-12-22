package org.lhy.iotplatform.config;

/**
 * 指令下发时设备离线策略。
 * LENIENT：宽松模式（默认），不 fail-fast，仍按 ACK 超时推进。
 * STRICT：快速拒绝，设备离线直接拒绝下发。
 */
public enum OfflinePolicy {
    LENIENT,
    STRICT
}
