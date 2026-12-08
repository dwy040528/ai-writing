package com.ai.aiwriting.novel.project.pojo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateNovelRequest(
        @NotBlank @Size(max = 25) String name,
        @NotBlank @Size(max = 15) String genre,
        @Size(max = 500) String description,
        boolean removeCover) {}
