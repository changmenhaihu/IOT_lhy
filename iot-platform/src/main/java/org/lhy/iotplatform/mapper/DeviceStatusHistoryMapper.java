package org.lhy.iotplatform.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.lhy.iotplatform.entity.DeviceStatusHistory;

@Mapper
public interface DeviceStatusHistoryMapper extends BaseMapper<DeviceStatusHistory> {
}
