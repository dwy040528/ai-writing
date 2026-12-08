package com.ai.aiwriting.novel.plot.pojo.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CreateCharacterRequest(
        @NotBlank @Size(max = 100) String name,
        @Size(max = 20) String gender,
        @Size(max = 50) String age,
        @Min(0) @Max(3) Integer roleType,
        @Size(max = 200) String identity,
        @Size(max = 16000) String appearance,
        @Size(max = 16000) String personality,
        @Size(max = 16000) String background,
        @Size(max = 50) List<@NotNull @Valid CharacterExtraField> extra
) {}
