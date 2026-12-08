package com.ai.aiwriting.ai.chat;

import com.ai.aiwriting.novel.chat.controller.ChatController;
import com.ai.aiwriting.novel.chat.pojo.vo.ChatEvent;
import com.ai.aiwriting.novel.chat.service.ChatService;
import com.ai.aiwriting.novel.chat.service.ConversationService;
import com.ai.aiwriting.common.exception.GlobalExceptionHandler;
import com.ai.aiwriting.common.context.CurrentUser;
import com.ai.aiwriting.common.context.CurrentUserContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import reactor.core.publisher.Flux;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ChatControllerTest {
    @AfterEach void clear() {CurrentUserContext.clear();}

    @Test void returnsJsonForErrorsBeforeStreamStarts() throws Exception {
        var service = mock(ChatService.class);
        when(service.stream(anyLong(), anyLong(), anyLong(), any())).thenThrow(new com.ai.aiwriting.common.exception.BizException(
                com.ai.aiwriting.common.exception.CommonErrorCode.PARAM_INVALID));
        var mvc = MockMvcBuilders.standaloneSetup(new ChatController(service, mock(ConversationService.class)))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        CurrentUserContext.set(new CurrentUser(7L,"作者","COMMON_USER"));
        mvc.perform(post("/api/novel/novels/1/conversations/2/stream").contentType("application/json")
                .accept("text/event-stream").content("{}"))
                .andExpect(status().isBadRequest()).andExpect(content().contentTypeCompatibleWith("application/json"));
    }

    @Test void emitsDeltaAndDone() throws Exception {
        var service = mock(ChatService.class);
        when(service.stream(eq(7L), eq(1L), eq(2L), any())).thenReturn(Flux.just(
                new ChatEvent(ChatEvent.Type.STATUS, "processing"), new ChatEvent(ChatEvent.Type.DELTA, "你好")));
        var mvc = MockMvcBuilders.standaloneSetup(new ChatController(service, mock(ConversationService.class))).setControllerAdvice(new GlobalExceptionHandler()).build();
        CurrentUserContext.set(new CurrentUser(7L,"作者","COMMON_USER"));
        var result = mvc.perform(post("/api/novel/novels/1/conversations/2/stream").contentType("application/json")
                .content("{\"content\":\"你好\"}"))
                .andExpect(request().asyncStarted()).andReturn();
        var body = mvc.perform(asyncDispatch(result)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(body.contains("event:status\ndata:{\"phase\":\"processing\"}"));
        assertTrue(body.contains("event:delta\ndata:{\"text\":\"你好\"}"));
        assertTrue(body.contains("event:done"));
    }

    @Test void emitsFailureWithoutDone() throws Exception {
        var service = mock(ChatService.class);
        when(service.stream(anyLong(), anyLong(), anyLong(), any())).thenReturn(Flux.error(new IllegalStateException("private details")));
        var mvc = MockMvcBuilders.standaloneSetup(new ChatController(service, mock(ConversationService.class))).build();
        CurrentUserContext.set(new CurrentUser(7L,"作者","COMMON_USER"));
        var result = mvc.perform(post("/api/novel/novels/1/conversations/2/stream").contentType("application/json").content("{}"))
                .andExpect(request().asyncStarted()).andReturn();
        var body = mvc.perform(asyncDispatch(result)).andReturn().getResponse().getContentAsString();
        assertTrue(body.contains("event:error"));assertFalse(body.contains("private details"));assertFalse(body.contains("event:done"));
    }
}
