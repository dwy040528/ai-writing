package com.ai.aiwriting.auth.service;

import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.auth.pojo.vo.LoginVo;
import com.ai.aiwriting.auth.pojo.vo.RegisterVo;
import com.ai.aiwriting.user.pojo.po.User;
import com.ai.aiwriting.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl {
    private final UserService userService;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;

    public String login(LoginVo loginVo) {
        if (loginVo == null || !StringUtils.hasText(loginVo.getAccount())
                || !StringUtils.hasText(loginVo.getPassword())) {
            throw new BizException(CommonErrorCode.PARAM_INVALID);
        }

        String account = loginVo.getAccount().trim();
        User user = userService.findByAccount(account);

        if (user == null || !passwordMatches(loginVo.getPassword(), user.getPassword())) {
            throw new BizException(CommonErrorCode.AUTHENTICATION_FAILED);
        }
        userService.ensureCanLogin(user);

        return jwtTokenService.createToken(user);
    }

    public void register(RegisterVo registerVo) {
        if (registerVo == null || !StringUtils.hasText(registerVo.getAccount())
                || !StringUtils.hasText(registerVo.getPassword())) {
            throw new BizException(CommonErrorCode.PARAM_INVALID);
        }

        String account = registerVo.getAccount().trim();
        userService.register(
                account,
                registerVo.getUsername(),
                passwordEncoder.encode(registerVo.getPassword()));
    }

    private boolean passwordMatches(String rawPassword, String encodedPassword) {
        if (!StringUtils.hasText(encodedPassword)) {
            return false;
        }
        try {
            return passwordEncoder.matches(rawPassword, encodedPassword);
        } catch (IllegalArgumentException exception) {
            // Treat malformed stored hashes as invalid credentials without exposing storage details.
            return false;
        }
    }

}
