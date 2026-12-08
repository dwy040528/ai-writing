package com.ai.aiwriting.auth;

import com.ai.aiwriting.auth.controller.AuthController;
import com.ai.aiwriting.auth.service.AuthServiceImpl;
import com.ai.aiwriting.auth.service.JwtTokenService;
import com.ai.aiwriting.common.exception.*;
import com.ai.aiwriting.common.context.CurrentUserContext;
import com.ai.aiwriting.security.interceptor.JwtAuthInterceptor;
import com.ai.aiwriting.user.controller.UserController;
import com.ai.aiwriting.user.mapper.UserMapper;
import com.ai.aiwriting.user.pojo.enums.*;
import com.ai.aiwriting.user.pojo.po.User;
import com.ai.aiwriting.user.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.*;

class AuthFlowTest {
    @AfterEach void clear() {CurrentUserContext.clear();}

    @Test void loginAndProfileAndUnauthorized() throws Exception {
        var mapper = mock(UserMapper.class);
        var users = new UserService(mapper);
        var passwords = new BCryptPasswordEncoder();
        var jwt = new JwtTokenService("test-secret-at-least-32-characters-long",3600000);
        User user = new User();user.setId(12L);user.setAccount("writer");user.setUsername("作者");
        user.setRole(UserRole.COMMON_USER);user.setStatus(UserStatus.NORMAL);user.setPassword(passwords.encode("password"));
        when(mapper.selectOne(any())).thenReturn(user);
        when(mapper.selectById(12L)).thenReturn(user);
        var auth = MockMvcBuilders.standaloneSetup(new AuthController(new AuthServiceImpl(users,passwords,jwt)))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        var body = auth.perform(post("/api/auth/login").contentType("application/json")
                .content("{\"account\":\"writer\",\"password\":\"password\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String token = new JsonMapper().readTree(body).get("data").asString();
        var profile = MockMvcBuilders.standaloneSetup(new UserController(users))
                .addInterceptors(new JwtAuthInterceptor(jwt,new JsonMapper()))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        profile.perform(get("/api/user/me")).andExpect(status().isUnauthorized());
        profile.perform(get("/api/user/me").header("Authorization","Bearer broken")).andExpect(status().isUnauthorized());
        var response = profile.perform(get("/api/user/me").header("Authorization","Bearer "+token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var data = new JsonMapper().readTree(response).get("data");
        assertEquals("12",data.get("userId").asString());assertNull(data.get("password"));
        assertNull(CurrentUserContext.get());
        auth.perform(post("/api/auth/login").contentType("application/json")
                .content("{\"account\":\"writer\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized());
        auth.perform(post("/api/auth/login").contentType("application/json")
                .content("{\"account\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test void registersEncryptedPasswordAndRejectsDuplicate() throws Exception {
        var mapper = mock(UserMapper.class);
        var passwords = new BCryptPasswordEncoder();
        when(mapper.insert(any(User.class))).thenReturn(1);
        when(mapper.selectCount(any())).thenReturn(0L,1L);
        var mvc = MockMvcBuilders.standaloneSetup(new AuthController(new AuthServiceImpl(new UserService(mapper),passwords,
                new JwtTokenService("test-secret-at-least-32-characters-long",3600000))))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(post("/api/auth/register").contentType("application/json")
                .content("{\"account\":\"writer\",\"password\":\"password\"}"))
                .andExpect(status().isOk());
        var captor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(mapper).insert(captor.capture());
        assertTrue(passwords.matches("password",captor.getValue().getPassword()));
        assertEquals("writer",captor.getValue().getUsername());
        mvc.perform(post("/api/auth/register").contentType("application/json")
                .content("{\"account\":\"writer\",\"password\":\"password\"}"))
                .andExpect(status().isConflict());
    }
}
