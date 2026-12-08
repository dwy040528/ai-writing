package com.ai.aiwriting.novel.project.controller;

import com.ai.aiwriting.common.BaseController;
import com.ai.aiwriting.common.response.Result;
import com.ai.aiwriting.novel.project.pojo.dto.CreateNovelRequest;
import com.ai.aiwriting.novel.project.pojo.dto.UpdateNovelRequest;
import com.ai.aiwriting.novel.project.pojo.vo.NovelView;
import com.ai.aiwriting.novel.project.service.NovelService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/novel")
@RequiredArgsConstructor
public class NovelController extends BaseController {
    private final NovelService novels;

    @GetMapping("/novels")
    public Result<List<NovelView>> list() {
        return Result.success(novels.list(currentUserId()));
    }

    @GetMapping("/novels/{id}")
    public Result<NovelView> detail(@PathVariable Long id) {
        return Result.success(novels.detail(currentUserId(), id));
    }

    @PostMapping(value = "/create", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<NovelView> create(@Valid @RequestPart("metadata") CreateNovelRequest metadata,
                                   @RequestPart(value = "cover", required = false) MultipartFile cover) {
        return Result.success(novels.create(currentUserId(), metadata, cover));
    }

    @PutMapping(value = "/novels/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<NovelView> update(@PathVariable Long id,
                                   @Valid @RequestPart("metadata") UpdateNovelRequest metadata,
                                   @RequestPart(value = "cover", required = false) MultipartFile cover) {
        return Result.success(novels.update(currentUserId(), id, metadata, cover));
    }

    @GetMapping("/novel-covers/{filename}")
    public ResponseEntity<Resource> cover(@PathVariable String filename) {
        var path = novels.cover(currentUserId(), filename);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(filename.endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG)
                .header("X-Content-Type-Options", "nosniff").body(new FileSystemResource(path));
    }
}
