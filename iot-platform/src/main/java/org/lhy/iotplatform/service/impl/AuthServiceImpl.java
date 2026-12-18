package org.lhy.iotplatform.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.dto.security.ChangePasswordRequest;
import org.lhy.iotplatform.dto.security.CurrentUserResponse;
import org.lhy.iotplatform.dto.security.LoginRequest;
import org.lhy.iotplatform.dto.security.LoginResponse;
import org.lhy.iotplatform.entity.SysUser;
import org.lhy.iotplatform.exception.ApiException;
import org.lhy.iotplatform.mapper.SysUserMapper;
import org.lhy.iotplatform.security.TokenService;
import org.lhy.iotplatform.service.AuthService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final SysUserMapper sysUserMapper;
    private final TokenService tokenService;
    private final PasswordEncoder passwordEncoder;

    @Override
    public LoginResponse login(LoginRequest request) {
        String username = request.username().trim();
        SysUser user = sysUserMapper.selectOne(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
        if (user == null || !passwordEncoder.matches(request.password(), user.getPassword())) {
            throw ApiException.unauthorized("用户名或密码错误");
        }
        if (!Integer.valueOf(1).equals(user.getStatus())) {
            throw ApiException.forbidden("账号已被禁用");
        }
        TokenService.IssuedToken issued = tokenService.issueToken(
                user.getId(), user.getUsername(), user.getNickname());
        return new LoginResponse(issued.token(), "Bearer", issued.expiresInSeconds(),
                user.getId(), user.getUsername(), user.getNickname());
    }

    @Override
    public void logout(String token) {
        tokenService.removeToken(token);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(Long userId, ChangePasswordRequest request) {
        if (!request.newPassword().equals(request.confirmPassword())) {
            throw ApiException.badRequest("两次新密码不一致");
        }
        if (request.oldPassword().equals(request.newPassword())) {
            throw ApiException.badRequest("新密码不能与旧密码相同");
        }
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw ApiException.unauthorized("登录已失效，请重新登录");
        }
        if (!passwordEncoder.matches(request.oldPassword(), user.getPassword())) {
            throw ApiException.badRequest("原密码错误");
        }
        sysUserMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, userId)
                .set(SysUser::getPassword, passwordEncoder.encode(request.newPassword())));
        tokenService.kickOutAll(userId);
    }

    @Override
    public CurrentUserResponse me(Long userId) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw ApiException.unauthorized("登录已失效，请重新登录");
        }
        return new CurrentUserResponse(user.getId(), user.getUsername(), user.getNickname(),
                user.getEmail(), tokenService.getPermKeys(userId));
    }
}
