package com.ai.aiwriting.novel.plot.controller;

import com.ai.aiwriting.common.BaseController;
import com.ai.aiwriting.common.response.Result;
import com.ai.aiwriting.novel.plot.pojo.dto.CreateCharacterRequest;
import com.ai.aiwriting.novel.plot.pojo.dto.SortCharactersRequest;
import com.ai.aiwriting.novel.plot.pojo.dto.UpdateCharacterRequest;
import com.ai.aiwriting.novel.plot.pojo.vo.CharacterSummary;
import com.ai.aiwriting.novel.plot.pojo.vo.CharacterView;
import com.ai.aiwriting.novel.plot.service.CharacterService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/novel/novels/{novelId}/characters")
@RequiredArgsConstructor
public class CharacterController extends BaseController {
    private final CharacterService characters;

    @PostMapping
    public Result<CharacterView> create(@PathVariable Long novelId, @Valid @RequestBody CreateCharacterRequest request) {
        return Result.success(characters.create(currentUserId(), novelId, request));
    }

    @GetMapping
    public Result<List<CharacterSummary>> list(@PathVariable Long novelId, @RequestParam(required = false) String name,
                                               @RequestParam(required = false) Integer roleType) {
        return Result.success(characters.list(currentUserId(), novelId, name, roleType));
    }

    @GetMapping("/{characterId}")
    public Result<CharacterView> detail(@PathVariable Long novelId, @PathVariable Long characterId) {
        return Result.success(characters.detail(currentUserId(), novelId, characterId));
    }

    @PutMapping("/{characterId}")
    public Result<CharacterView> update(@PathVariable Long novelId, @PathVariable Long characterId,
                                        @Valid @RequestBody UpdateCharacterRequest request) {
        return Result.success(characters.update(currentUserId(), novelId, characterId, request));
    }

    @PutMapping("/sort")
    public Result<Void> sort(@PathVariable Long novelId, @Valid @RequestBody SortCharactersRequest request) {
        characters.sort(currentUserId(), novelId, request.characterIds());
        return Result.success();
    }

    @DeleteMapping("/{characterId}")
    public Result<Void> remove(@PathVariable Long novelId, @PathVariable Long characterId) {
        characters.remove(currentUserId(), novelId, characterId);
        return Result.success();
    }
}
