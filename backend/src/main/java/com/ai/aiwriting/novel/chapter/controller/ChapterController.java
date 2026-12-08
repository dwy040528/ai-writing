package com.ai.aiwriting.novel.chapter.controller;

import com.ai.aiwriting.common.BaseController;
import com.ai.aiwriting.common.response.Result;
import com.ai.aiwriting.novel.chapter.pojo.dto.CreateChapterRequest;
import com.ai.aiwriting.novel.chapter.pojo.dto.UpdateChapterRequest;
import com.ai.aiwriting.novel.chapter.pojo.vo.ChapterView;
import com.ai.aiwriting.novel.chapter.service.ChapterService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/novel/novels/{novelId}/chapters")
@RequiredArgsConstructor
public class ChapterController extends BaseController {
    private final ChapterService chapters;
    @GetMapping
    public Result<List<ChapterView>> list(@PathVariable Long novelId) {
        return Result.success(chapters.list(currentUserId(), novelId));
    }
    @PostMapping
    public Result<ChapterView> create(@PathVariable Long novelId, @Valid @RequestBody CreateChapterRequest request) {
        return Result.success(chapters.create(currentUserId(), novelId, request));
    }
    @GetMapping("/{chapterId}")
    public Result<ChapterView> detail(@PathVariable Long novelId, @PathVariable Long chapterId) {
        return Result.success(chapters.detail(currentUserId(), novelId, chapterId));
    }
    @PutMapping("/{chapterId}")
    public Result<ChapterView> update(@PathVariable Long novelId, @PathVariable Long chapterId,
                                      @Valid @RequestBody UpdateChapterRequest request) {
        return Result.success(chapters.update(currentUserId(), novelId, chapterId, request));
    }
}
