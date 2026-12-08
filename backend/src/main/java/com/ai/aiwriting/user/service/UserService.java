package com.ai.aiwriting.user.service;

import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.user.mapper.UserMapper;
import com.ai.aiwriting.user.pojo.enums.UserRole;
import com.ai.aiwriting.user.pojo.enums.UserStatus;
import com.ai.aiwriting.user.pojo.po.User;
import com.ai.aiwriting.user.pojo.vo.UserProfile;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.ethlo.time.DateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class UserService {
    private final UserMapper userMapper;

    /**
     * 获取用户信息/验证用户是否存在
     * */
    public UserProfile getProfile(Long userId) {
        User user = userMapper.selectById(userId);
        ensureCanLogin(user);
        return new UserProfile(user.getId().toString(), user.getAccount(),
                user.getUsername(), user.getRole().name());
    }

    public User findByAccount(String account) {
        return userMapper.selectOne(
                Wrappers.<User>lambdaQuery().eq(User::getAccount, account));
    }

    public void ensureCanLogin(User user) {
        if (user == null || user.getStatus() != UserStatus.NORMAL) {
            throw new BizException(CommonErrorCode.FORBIDDEN);
        }
    }

    public void register(String account, String username, String encodedPassword) {
        Long existingCount = userMapper.selectCount(
                Wrappers.<User>lambdaQuery().eq(User::getAccount, account));
        if (existingCount != null && existingCount > 0) {
            throw new BizException(CommonErrorCode.ACCOUNT_ALREADY_EXISTS);
        }

        User user = new User();
        user.setAccount(account);
        user.setUsername(StringUtils.hasText(username) ? username.trim() : account);
        user.setPassword(encodedPassword);
        user.setRole(UserRole.COMMON_USER);
        user.setStatus(UserStatus.NORMAL);
        user.setCreateTime(LocalDateTime.now());

        try {
            if (userMapper.insert(user) != 1) {
                throw new BizException(CommonErrorCode.INTERNAL_ERROR);
            }
        } catch (DuplicateKeyException exception) {
            // The database unique index closes the race between the pre-check and insert.
            throw new BizException(CommonErrorCode.ACCOUNT_ALREADY_EXISTS);
        }
    }
}
