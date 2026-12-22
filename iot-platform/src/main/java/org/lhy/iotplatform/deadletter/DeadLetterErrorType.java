package org.lhy.iotplatform.deadletter;

/**
 * 死信写入原因分类。
 * <p>
 * 替代原先散落在调用方的裸字符串（"DATA"/"UNKNOWN"/"QUEUE_OVERFLOW"），
 * 便于后续死信管理接口按类型筛选、统计与重放决策。
 */
public enum DeadLetterErrorType {
    /** 数据类异常：截断、约束冲突、非法数据。 */
    DATA,
    /** 无法归类的其他异常。 */
    UNKNOWN,
    /** 有界队列溢出，淘汰最旧数据。 */
    QUEUE_OVERFLOW
}
