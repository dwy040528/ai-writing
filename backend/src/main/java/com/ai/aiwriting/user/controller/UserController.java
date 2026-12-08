package com.ai.aiwriting.user.controller;

import com.ai.aiwriting.common.BaseController;
import com.ai.aiwriting.common.response.Result;
import com.ai.aiwriting.user.pojo.vo.UserProfile;
import com.ai.aiwriting.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class UserController extends BaseController {
    private final UserService userService;

    @GetMapping("/me")
    public Result<UserProfile> me() {
        return Result.success(userService.getProfile(currentUserId()));
    }
}
