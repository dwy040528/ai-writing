package com.ai.aiwriting.novel.plot.pojo.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.List;

public record SortCharactersRequest(@NotNull List<@NotNull @Positive Long> characterIds) {}
