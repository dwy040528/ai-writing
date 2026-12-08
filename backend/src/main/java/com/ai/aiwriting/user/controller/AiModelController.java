package com.ai.aiwriting.user.controller;

import com.ai.aiwriting.ai.api.AiModelOption;
import com.ai.aiwriting.ai.service.AiModelService;
import com.ai.aiwriting.common.response.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/ai/models")
@RequiredArgsConstructor
public class AiModelController {
    private final AiModelService service;

    @GetMapping
    public Result<List<AiModelOption>> list() {
        return Result.success(service.listChatModels());
    }

    @GetMapping("/embedding")
    public Result<List<AiModelOption>> listEmbedding() {
        return Result.success(service.listEmbeddingModels());
    }
}
