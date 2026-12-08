package com.ai.aiwriting.novel.trash.controller;

import com.ai.aiwriting.common.BaseController;
import com.ai.aiwriting.common.response.Result;
import com.ai.aiwriting.novel.trash.pojo.dto.RestoreRequest;
import com.ai.aiwriting.novel.trash.pojo.vo.TrashItem;
import com.ai.aiwriting.novel.trash.service.TrashService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/novel")
@RequiredArgsConstructor
public class TrashController extends BaseController {
    private final TrashService trash;

    @DeleteMapping("/novels/{id}")
    public Result<Void> removeNovel(@PathVariable Long id) {
        trash.remove(currentUserId(), id, "novel", id);
        return Result.success();
    }

    @DeleteMapping("/novels/{novelId}/chapters/{chapterId}")
    public Result<Void> removeChapter(@PathVariable Long novelId, @PathVariable Long chapterId) {
        trash.remove(currentUserId(), novelId, "chapter", chapterId);
        return Result.success();
    }

    @DeleteMapping("/novels/{novelId}/outlines/{outlineId}")
    public Result<Void> removeOutline(@PathVariable Long novelId, @PathVariable Long outlineId) {
        trash.remove(currentUserId(), novelId, "outline", outlineId);
        return Result.success();
    }

    @DeleteMapping("/novels/{novelId}/conversations/{conversationId}")
    public Result<Void> removeConversation(@PathVariable Long novelId, @PathVariable Long conversationId) {
        trash.remove(currentUserId(), novelId, "conversation", conversationId);
        return Result.success();
    }

    @GetMapping("/trash")
    public Result<List<TrashItem>> listNovels() {
        return Result.success(trash.listNovels(currentUserId()));
    }

    @PostMapping("/trash/novel/{id}/restore")
    public Result<Void> restoreNovel(@PathVariable Long id) {
        trash.restoreNovel(currentUserId(), id);
        return Result.success();
    }

    @DeleteMapping("/trash/novel/{id}")
    public Result<Void> purgeNovel(@PathVariable Long id) {
        trash.purgeNovel(currentUserId(), id);
        return Result.success();
    }

    @GetMapping("/novels/{novelId}/trash")
    public Result<List<TrashItem>> listContents(@PathVariable Long novelId) {
        return Result.success(trash.listContents(currentUserId(), novelId));
    }

    @PostMapping("/novels/{novelId}/trash/restore")
    public Result<Void> restoreContents(@PathVariable Long novelId, @Valid @RequestBody RestoreRequest request) {
        trash.restoreContents(currentUserId(), novelId, request.items());
        return Result.success();
    }

    @PostMapping("/novels/{novelId}/trash/purge")
    public Result<Void> purgeContents(@PathVariable Long novelId, @Valid @RequestBody RestoreRequest request) {
        trash.purgeContents(currentUserId(), novelId, request.items());
        return Result.success();
    }
}
