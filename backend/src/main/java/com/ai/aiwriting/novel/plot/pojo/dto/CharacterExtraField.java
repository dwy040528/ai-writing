package com.ai.aiwriting.novel.plot.pojo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CharacterExtraField(
        @NotBlank @Size(max = 100) String label,
        @NotBlank @Size(max = 2000) String value
) {}
