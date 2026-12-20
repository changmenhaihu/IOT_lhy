package org.lhy.iotplatform.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.lhy.iotplatform.entity.DeviceCommand;

@Mapper
public interface DeviceCommandMapper extends BaseMapper<DeviceCommand> {
}
