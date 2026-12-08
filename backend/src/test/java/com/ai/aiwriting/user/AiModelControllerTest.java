package com.ai.aiwriting.user;

import com.ai.aiwriting.ai.api.AiModelOption;
import com.ai.aiwriting.ai.service.AiModelService;
import com.ai.aiwriting.user.controller.AiModelController;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AiModelControllerTest {
    @Test void listsModelsThroughUserModuleWithoutExposingSecrets() throws Exception {
        var models = mock(AiModelService.class);
        when(models.listChatModels()).thenReturn(List.of(new AiModelOption("deepseek", "deepseek-flash")));
        when(models.listEmbeddingModels()).thenReturn(List.of(new AiModelOption("ollama", "test-embedding")));
        var mvc = standaloneSetup(new AiModelController(models)).build();
        mvc.perform(get("/api/ai/models"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].provider").value("deepseek"))
                .andExpect(jsonPath("$.data[0].modelName").value("deepseek-flash"))
                .andExpect(jsonPath("$.data[0].apiKey").doesNotExist())
                .andExpect(jsonPath("$.data[0].baseUrl").doesNotExist());
        verify(models).listChatModels();
        mvc.perform(get("/api/ai/models/embedding"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].provider").value("ollama"))
                .andExpect(jsonPath("$.data[0].modelName").value("test-embedding"));
    }
}
