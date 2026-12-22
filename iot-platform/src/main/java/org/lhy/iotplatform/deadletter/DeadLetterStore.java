package org.lhy.iotplatform.deadletter;

/**
 * 死信存储抽象。
 * <p>
 * 调用方只依赖本接口，不感知具体落地介质。当前默认实现为本地 JSONL
 * （{@link JsonlDeadLetterStore}），后续可无缝替换为数据库 / 对象存储，
 * 支撑死信重放、检索与管理接口，无需改动入库流水线。
 * <p>
 * 实现约定：写入失败不得向调用方抛出异常（死信写入属尽力而为，
 * 失败只记录日志），避免二次冲击已处于故障态的入库链路。
 */
public interface DeadLetterStore {

    /**
     * 持久化一条死信记录。
     *
     * @param record 死信记录
     */
    void write(DeadLetterRecord record);
}
