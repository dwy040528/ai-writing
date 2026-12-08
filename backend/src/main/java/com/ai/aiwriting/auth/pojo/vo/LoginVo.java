package com.ai.aiwriting.auth.pojo.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;


@Setter
@Getter
public class LoginVo {
    @NotBlank(message = "账号不能为空")
    @Size(max = 15, message = "账号长度不能超过15位")
    private String account;

    @NotBlank(message = "密码不能为空")
    @Size(max = 20, message = "密码长度不能超过20位")
    private String password;
}
