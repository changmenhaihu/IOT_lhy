package org.lhy.iotplatform.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.lhy.iotplatform.entity.SysUser;

import java.util.List;

@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {

    @Select("""
            SELECT DISTINCT p.perm_key
            FROM sys_user_role ur
            JOIN sys_role_permission rp ON ur.role_id = rp.role_id
            JOIN sys_permission p ON rp.perm_id = p.id
            WHERE ur.user_id = #{userId}
              AND p.status = 1
            """)
    List<String> selectPermKeysByUserId(@Param("userId") Long userId);
}
