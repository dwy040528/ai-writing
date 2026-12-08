package com.ai.aiwriting.novel;

import com.ai.aiwriting.auth.service.JwtTokenService;
import com.ai.aiwriting.config.SecurityConfig;
import com.ai.aiwriting.common.exception.GlobalExceptionHandler;
import com.ai.aiwriting.novel.chapter.controller.ChapterController;
import com.ai.aiwriting.novel.chapter.controller.VolumeController;
import com.ai.aiwriting.novel.chapter.pojo.dto.CreateChapterRequest;
import com.ai.aiwriting.novel.chapter.pojo.vo.ChapterView;
import com.ai.aiwriting.novel.chapter.service.ChapterService;
import com.ai.aiwriting.novel.chapter.service.VolumeService;
import com.ai.aiwriting.novel.project.controller.NovelController;
import com.ai.aiwriting.novel.project.service.NovelService;
import com.ai.aiwriting.novel.trash.pojo.dto.RestoreRequest.Item;
import com.ai.aiwriting.security.interceptor.JwtAuthInterceptor;
import com.ai.aiwriting.user.pojo.enums.UserRole;
import com.ai.aiwriting.user.pojo.po.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NovelControllerRouteTest {
    @TempDir Path directory;

    @Test void trashRoutesRequireAuthenticationAndValidateRestoreItems() throws Exception {
        try (var context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext()); context.register(TestConfiguration.class); context.refresh();
            MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
            var trash = context.getBean(com.ai.aiwriting.novel.trash.service.TrashService.class);
            String home = "/api/novel/trash";
            String novel = "/api/novel/novels/1";
            String contents = novel + "/trash";
            mvc.perform(get(home)).andExpect(status().isUnauthorized());
            mvc.perform(get(contents)).andExpect(status().isUnauthorized());
            mvc.perform(delete(novel + "/chapters/2")).andExpect(status().isUnauthorized());
            mvc.perform(post(contents + "/restore").contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isUnauthorized());
            verifyNoInteractions(trash);
            User user = new User(); user.setId(12L); user.setUsername("writer"); user.setRole(UserRole.COMMON_USER);
            String token = "Bearer " + context.getBean(JwtTokenService.class).createToken(user);
            mvc.perform(get(home).header("Authorization", token)).andExpect(status().isOk());
            mvc.perform(get(contents).header("Authorization", token)).andExpect(status().isOk());
            mvc.perform(delete(novel).header("Authorization", token)).andExpect(status().isOk());
            mvc.perform(delete(novel + "/chapters/2").header("Authorization", token)).andExpect(status().isOk());
            mvc.perform(delete(novel + "/outlines/3").header("Authorization", token)).andExpect(status().isOk());
            mvc.perform(delete(novel + "/conversations/4").header("Authorization", token)).andExpect(status().isOk());
            mvc.perform(post(home + "/novel/1/restore").header("Authorization", token)).andExpect(status().isOk());
            mvc.perform(post(contents + "/restore").header("Authorization", token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"items":[{"type":"chapter","id":"9007199254740993"},{"type":"volume","id":"2"}]}
                            """))
                    .andExpect(status().isOk());
            verify(trash).listNovels(12L);
            verify(trash).listContents(12L, 1L);
            verify(trash).remove(12L, 1L, "novel", 1L);
            verify(trash).remove(12L, 1L, "chapter", 2L);
            verify(trash).remove(12L, 1L, "outline", 3L);
            verify(trash).remove(12L, 1L, "conversation", 4L);
            verify(trash).restoreNovel(12L, 1L);
            verify(trash).restoreContents(12L, 1L, List.of(new Item("chapter", 9007199254740993L), new Item("volume", 2L)));
            for (String invalid : List.of("{}", "{\"items\":[]}", "{\"items\":[null]}",
                    "{\"items\":[{\"type\":\"chapter\",\"id\":0}]}")) {
                mvc.perform(post(contents + "/restore").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content(invalid)).andExpect(status().isBadRequest());
            }
        }
    }

    @Test
    void newRoutesUseConfiguredAuthenticationInterceptor() throws Exception {
        try (var context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            context.register(TestConfiguration.class);
            context.refresh();
            MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
            NovelService novels = context.getBean(NovelService.class);
            JwtTokenService jwt = context.getBean(JwtTokenService.class);
            User user = new User();
            user.setId(12L);
            user.setUsername("writer");
            user.setRole(UserRole.COMMON_USER);
            String token = "Bearer " + jwt.createToken(user);
            String base = "/api/novel/novels";
            String create = "/api/novel/create";
            String cover = "/api/novel/novel-covers/cover.png";
            var metadata = new MockMultipartFile("metadata", "", "application/json",
                    "{\"name\":\"作品\",\"genre\":\"科幻\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));

            mvc.perform(get(base)).andExpect(status().isUnauthorized());
            mvc.perform(get(base + "/1")).andExpect(status().isUnauthorized());
            mvc.perform(multipart(create).file(metadata)).andExpect(status().isUnauthorized());
            mvc.perform(get(cover)).andExpect(status().isUnauthorized());
            mvc.perform(get(base).header("Authorization", "Bearer broken")).andExpect(status().isUnauthorized());
            verifyNoInteractions(novels);

            when(novels.list(12L)).thenReturn(List.of());
            Path file = directory.resolve("cover.png");
            Files.write(file, new byte[]{1, 2, 3});
            when(novels.cover(12L, "cover.png")).thenReturn(file);
            mvc.perform(get(base).header("Authorization", token)).andExpect(status().isOk());
            mvc.perform(get(base + "/1").header("Authorization", token)).andExpect(status().isOk());
            mvc.perform(multipart(create).file(metadata).header("Authorization", token)).andExpect(status().isOk());
            mvc.perform(get(cover).header("Authorization", token)).andExpect(status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().contentType(MediaType.IMAGE_PNG));
            verify(novels).list(12L);
            verify(novels).detail(12L, 1L);
            verify(novels).create(eq(12L), any(), isNull());
            verify(novels).cover(12L, "cover.png");
        }
    }

    @Test
    void chapterAndVolumeRoutesValidateRequestsAndAllowDesktopCors() throws Exception {
        try (var context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            context.register(TestConfiguration.class);
            context.refresh();
            MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
            ChapterService chapters = context.getBean(ChapterService.class);
            VolumeService volumes = context.getBean(VolumeService.class);
            User user = new User(); user.setId(12L); user.setUsername("writer"); user.setRole(UserRole.COMMON_USER);
            String token = "Bearer " + context.getBean(JwtTokenService.class).createToken(user);
            String base = "/api/novel/novels/1";
            mvc.perform(get(base + "/volumes")).andExpect(status().isUnauthorized());
            mvc.perform(post(base + "/chapters").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"title\":\"章节\"}")).andExpect(status().isUnauthorized());
            mvc.perform(options(base + "/volumes/2").header("Origin", "http://localhost:5173")
                    .header("Access-Control-Request-Method", "DELETE")
                    .header("Access-Control-Request-Headers", "Authorization,Content-Type"))
                    .andExpect(status().isOk());
            mvc.perform(options(base + "/chapters/2").header("Origin", "http://localhost:5173")
                    .header("Access-Control-Request-Method", "PUT")
                    .header("Access-Control-Request-Headers", "Authorization,Content-Type"))
                    .andExpect(status().isOk());
            mvc.perform(post(base + "/chapters").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"title\":\"  \"}")).andExpect(status().isBadRequest());
            mvc.perform(post(base + "/volumes").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"  \"}")).andExpect(status().isBadRequest());
            long largeId = 9007199254740993L;
            when(chapters.create(eq(12L), eq(1L), any())).thenReturn(new ChapterView("3", "章节", "", 0, 0, Long.toString(largeId)));
            mvc.perform(post(base + "/chapters").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"title\":\"章节\",\"volumeId\":\"9007199254740993\"}"))
                    .andExpect(status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.volumeId").value("9007199254740993"));
            verify(chapters).create(12L, 1L, new CreateChapterRequest("章节", largeId));
            mvc.perform(delete(base + "/volumes/2").header("Authorization", token)).andExpect(status().isOk());
            verify(volumes).remove(12L, 1L, 2L);
        }
    }

    @Configuration
    @EnableWebMvc
    @Import(SecurityConfig.class)
    static class TestConfiguration {
        @Bean NovelService novels() { return mock(NovelService.class); }
        @Bean NovelController novelController(NovelService novels) { return new NovelController(novels); }
        @Bean ChapterService chapters() { return mock(ChapterService.class); }
        @Bean VolumeService volumes() { return mock(VolumeService.class); }
        @Bean ChapterController chapterController(ChapterService chapters) { return new ChapterController(chapters); }
        @Bean VolumeController volumeController(VolumeService volumes) { return new VolumeController(volumes); }
        @Bean com.ai.aiwriting.novel.trash.service.TrashService trash() { return mock(com.ai.aiwriting.novel.trash.service.TrashService.class); }
        @Bean com.ai.aiwriting.novel.trash.controller.TrashController trashController(com.ai.aiwriting.novel.trash.service.TrashService trash) {
            return new com.ai.aiwriting.novel.trash.controller.TrashController(trash);
        }
        @Bean GlobalExceptionHandler exceptionHandler() { return new GlobalExceptionHandler(); }
        @Bean JwtTokenService jwtTokenService() { return new JwtTokenService("test-secret-at-least-32-characters-long", 3600000); }
        @Bean JwtAuthInterceptor jwtAuthInterceptor(JwtTokenService jwt) { return new JwtAuthInterceptor(jwt, new JsonMapper()); }
    }
}
