package org.lhy.iotplatform.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.dto.security.ChangePasswordRequest;
import org.lhy.iotplatform.dto.security.CurrentUserResponse;
import org.lhy.iotplatform.dto.security.LoginRequest;
import org.lhy.iotplatform.dto.security.LoginResponse;
import org.lhy.iotplatform.security.AuthAttributes;
import org.lhy.iotplatform.service.AuthService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@RequestAttribute(AuthAttributes.TOKEN) String token) {
        authService.logout(token);
    }

    @GetMapping("/me")
    public CurrentUserResponse me(@RequestAttribute(AuthAttributes.USER_ID) Long userId) {
        return authService.me(userId);
    }

    @PostMapping("/changePassword")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@RequestAttribute(AuthAttributes.USER_ID) Long userId,
                               @Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(userId, request);
    }
}
