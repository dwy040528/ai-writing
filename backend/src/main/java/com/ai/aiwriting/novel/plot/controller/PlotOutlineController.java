package com.ai.aiwriting.novel.plot.controller;

import com.ai.aiwriting.ai.api.AiModelOption;
import com.ai.aiwriting.common.BaseController;
import com.ai.aiwriting.common.response.Result;
import com.ai.aiwriting.novel.plot.pojo.dto.CreatePlotOutlineRequest;
import com.ai.aiwriting.novel.plot.pojo.dto.UpdatePlotOutlineRequest;
import com.ai.aiwriting.novel.plot.pojo.vo.PlotOutlineView;
import com.ai.aiwriting.novel.plot.service.PlotOutlineIndexService;
import com.ai.aiwriting.novel.plot.service.PlotOutlineService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/novel/novels/{novelId}/outlines")
@RequiredArgsConstructor
public class PlotOutlineController extends BaseController {
    private final PlotOutlineService outlines;
    private final PlotOutlineIndexService outlineIndex;

    @GetMapping
    public Result<List<PlotOutlineView>> list(@PathVariable Long novelId) {
        return Result.success(outlines.list(currentUserId(), novelId));
    }

    @PostMapping
    public Result<PlotOutlineView> create(@PathVariable Long novelId, @Valid @RequestBody CreatePlotOutlineRequest request) {
        return Result.success(outlines.create(currentUserId(), novelId, request));
    }

    @PutMapping("/{outlineId}")
    public Result<PlotOutlineView> update(@PathVariable Long novelId, @PathVariable Long outlineId,
                                          @Valid @RequestBody UpdatePlotOutlineRequest request) {
        return Result.success(outlines.update(currentUserId(), novelId, outlineId, request));
    }

    @PostMapping("/{outlineId}/embedding")
    public Result<Void> index(@PathVariable Long novelId, @PathVariable Long outlineId,
                              @RequestBody(required = false) AiModelOption embedding) {
        outlineIndex.index(currentUserId(), novelId, outlineId, embedding);
        return Result.success();
    }
}
