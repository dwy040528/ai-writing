package com.ai.aiwriting.novel.trash.pojo.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.List;

public record RestoreRequest(@NotEmpty List<@NotNull @Valid Item> items) {
    public record Item(@NotBlank String type, @NotNull @Positive Long id) {}
}
