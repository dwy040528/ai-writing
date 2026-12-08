package com.ai.aiwriting.auth.controller;

import com.ai.aiwriting.common.response.Result;
import com.ai.aiwriting.auth.pojo.vo.LoginVo;
import com.ai.aiwriting.auth.pojo.vo.RegisterVo;
import com.ai.aiwriting.auth.service.AuthServiceImpl;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户凭证接口
 * */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthServiceImpl authService;

    @PostMapping("/login")
    public Result<String> login(@Valid @RequestBody LoginVo loginVo) {
        return Result.success(authService.login(loginVo));
    }

    @PostMapping("/register")
    public Result<Void> register(@Valid @RequestBody RegisterVo registerVo) {
        authService.register(registerVo);
        return Result.success();
    }
}
