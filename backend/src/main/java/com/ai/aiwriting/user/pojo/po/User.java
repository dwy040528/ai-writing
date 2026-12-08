package com.ai.aiwriting.user.pojo.po;

import com.ai.aiwriting.user.pojo.enums.UserRole;
import com.ai.aiwriting.user.pojo.enums.UserStatus;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.ethlo.time.DateTime;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName(value = "user")
public class User {
    @TableId(type = IdType.AUTO)
    private Long id;
    /**
     * 用户账户
     * */
    private String account;
    /**
     * 用户名称
     * */
    private String username;
    private String password;
    /**
     * 用户头像存储路径
     * */
    private String avatar;
    private UserRole role;
    private UserStatus status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
