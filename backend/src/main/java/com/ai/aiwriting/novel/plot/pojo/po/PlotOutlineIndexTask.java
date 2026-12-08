package com.ai.aiwriting.novel.plot.pojo.po;

public record PlotOutlineIndexTask(long outlineId, long novelId, long userId, int outlineVersion, int attemptCount,
                                   String embeddingProvider, String embeddingModel) {}
