package org.lhy.iotplatform.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.lhy.iotplatform.entity.DeviceData;

import java.util.List;

@Mapper
public interface DeviceDataMapper extends BaseMapper<DeviceData> {

    /** 幂等批量写入：命中 uk_device_point_event 唯一键时跳过，其他数据错误仍会抛出 */
    @Insert({
            "<script>",
            "INSERT INTO device_data (device_id, point_key, metric_value, event_time, received_at) VALUES ",
            "<foreach collection='list' item='i' separator=','>",
            "(#{i.deviceId}, #{i.pointKey}, #{i.metricValue}, #{i.eventTime}, #{i.receivedAt})",
            "</foreach>",
            " ON DUPLICATE KEY UPDATE id = id",
            "</script>"
    })
    int insertIgnoreBatch(@Param("list") List<DeviceData> list);

    /** 幂等单行写入，用于批量失败后的逐条降级 */
    @Insert("INSERT INTO device_data (device_id, point_key, metric_value, event_time, received_at) VALUES "
            + "(#{data.deviceId}, #{data.pointKey}, #{data.metricValue}, #{data.eventTime}, #{data.receivedAt}) "
            + "ON DUPLICATE KEY UPDATE id = id")
    int insertIgnoreOne(@Param("data") DeviceData data);
}
