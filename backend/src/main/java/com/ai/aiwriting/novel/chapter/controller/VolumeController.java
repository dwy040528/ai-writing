package com.ai.aiwriting.novel.chapter.controller;

import com.ai.aiwriting.common.BaseController;
import com.ai.aiwriting.common.response.Result;
import com.ai.aiwriting.novel.chapter.pojo.dto.CreateVolumeRequest;
import com.ai.aiwriting.novel.chapter.pojo.vo.VolumeView;
import com.ai.aiwriting.novel.chapter.service.VolumeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/novel/novels/{novelId}/volumes")
@RequiredArgsConstructor
public class VolumeController extends BaseController {
    private final VolumeService volumes;

    @GetMapping
    public Result<List<VolumeView>> list(@PathVariable Long novelId) {
        return Result.success(volumes.list(currentUserId(), novelId));
    }

    @PostMapping
    public Result<VolumeView> create(@PathVariable Long novelId,
                                     @Valid @RequestBody CreateVolumeRequest request) {
        return Result.success(volumes.create(currentUserId(), novelId, request));
    }

    @DeleteMapping("/{volumeId}")
    public Result<Void> remove(@PathVariable Long novelId, @PathVariable Long volumeId) {
        volumes.remove(currentUserId(), novelId, volumeId);
        return Result.success();
    }
}
