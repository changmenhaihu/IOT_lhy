package org.lhy.iotplatform.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.lhy.iotplatform.entity.DeviceDataDeadLetter;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 死信持久化与状态流转。
 * <p>
 * 所有状态流转都带 {@code status = 'PENDING'} 前置条件，靠条件更新的影响行数
 * 判断是否抢占成功，从而在并发重放下保持终态隔离。
 */
@Mapper
public interface DeviceDataDeadLetterMapper extends BaseMapper<DeviceDataDeadLetter> {

    /**
     * 幂等写入死信：命中唯一键时只更新失败详情与尝试次数。
     * <p>
     * 刻意不更新 {@code status} 与 {@code replay_count}：RESOLVED / ABANDONED 是终态，
     * 入库侧的后续失败不得把已解决或已熔断的死信重新打开，这是防死信循环的核心。
     * {@code attempts} 取历史最大值，避免逐条降级与批量路径的计数互相回退。
     */
    @Update("INSERT INTO device_data_dead_letter "
            + "(device_id, point_key, metric_value, event_time, received_at, error_type, error, attempts, "
            + " status, replay_count, created_at, updated_at) "
            + "VALUES (#{d.deviceId}, #{d.pointKey}, #{d.metricValue}, #{d.eventTime}, #{d.receivedAt}, "
            + " #{d.errorType}, #{d.error}, #{d.attempts}, 'PENDING', 0, #{now}, #{now}) "
            + "ON DUPLICATE KEY UPDATE "
            + " metric_value = VALUES(metric_value), "
            + " received_at = VALUES(received_at), "
            + " error_type = VALUES(error_type), "
            + " error = VALUES(error), "
            + " attempts = GREATEST(attempts, VALUES(attempts)), "
            + " updated_at = VALUES(updated_at)")
    int upsert(@Param("d") DeviceDataDeadLetter row, @Param("now") LocalDateTime now);

    /**
     * 原子抢占一次重放额度：仅 PENDING 且未达上限时把 replay_count 加一。
     * 返回 0 表示状态已变化或额度耗尽，调用方据此拒绝重放。
     */
    @Update("UPDATE device_data_dead_letter "
            + "SET replay_count = replay_count + 1, last_replayed_at = #{now}, updated_at = #{now} "
            + "WHERE id = #{id} AND status = 'PENDING' AND replay_count < #{maxReplayAttempts}")
    int claimForReplay(@Param("id") long id,
                       @Param("maxReplayAttempts") int maxReplayAttempts,
                       @Param("now") LocalDateTime now);

    /** 重放成功：置终态 RESOLVED 并清空上一次重放错误。 */
    @Update("UPDATE device_data_dead_letter "
            + "SET status = 'RESOLVED', resolved_at = #{now}, last_error = NULL, updated_at = #{now} "
            + "WHERE id = #{id} AND status = 'PENDING'")
    int markResolved(@Param("id") long id, @Param("now") LocalDateTime now);

    /**
     * 重放失败：原地累加错误信息，绝不新增死信行。
     * {@code nextStatus} 由调用方按是否耗尽额度决定 PENDING 或 ABANDONED。
     */
    @Update("UPDATE device_data_dead_letter "
            + "SET error_type = #{errorType}, error = #{error}, last_error = #{error}, "
            + " status = #{nextStatus}, updated_at = #{now} "
            + "WHERE id = #{id} AND status = 'PENDING'")
    int markReplayFailed(@Param("id") long id,
                         @Param("errorType") String errorType,
                         @Param("error") String error,
                         @Param("nextStatus") String nextStatus,
                         @Param("now") LocalDateTime now);

    /** 人工放弃：置终态 ABANDONED，后续重放一律拒绝。 */
    @Update("UPDATE device_data_dead_letter "
            + "SET status = 'ABANDONED', last_error = #{reason}, updated_at = #{now} "
            + "WHERE id = #{id} AND status = 'PENDING'")
    int abandon(@Param("id") long id, @Param("reason") String reason, @Param("now") LocalDateTime now);

    /** 批量重放候选：仅 PENDING 且仍有额度，按进入死信的时间先后处理。 */
    @Select({"<script>",
            "SELECT id FROM device_data_dead_letter",
            "WHERE status = 'PENDING' AND replay_count &lt; #{maxReplayAttempts}",
            "<if test='deviceId != null'> AND device_id = #{deviceId}</if>",
            "<if test='errorType != null'> AND error_type = #{errorType}</if>",
            "ORDER BY created_at ASC, id ASC",
            "LIMIT #{limit}",
            "</script>"})
    List<Long> selectReplayableIds(@Param("deviceId") String deviceId,
                                   @Param("errorType") String errorType,
                                   @Param("maxReplayAttempts") int maxReplayAttempts,
                                   @Param("limit") int limit);
}