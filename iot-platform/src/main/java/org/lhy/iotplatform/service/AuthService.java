package org.lhy.iotplatform.service;

import org.lhy.iotplatform.dto.security.ChangePasswordRequest;
import org.lhy.iotplatform.dto.security.CurrentUserResponse;
import org.lhy.iotplatform.dto.security.LoginRequest;
import org.lhy.iotplatform.dto.security.LoginResponse;

public interface AuthService {

    LoginResponse login(LoginRequest request);

    void logout(String token);

    void changePassword(Long userId, ChangePasswordRequest request);

    CurrentUserResponse me(Long userId);
}
