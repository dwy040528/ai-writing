package com.ai.aiwriting.novel.plot.pojo.vo;

import com.ai.aiwriting.novel.plot.pojo.dto.CharacterExtraField;
import com.ai.aiwriting.novel.plot.pojo.po.NovelCharacter;

import java.time.LocalDateTime;
import java.util.List;

public record CharacterView(String id, String novelId, String name, String gender, String age, int roleType,
                            String identity, String appearance, String personality, String background,
                            List<CharacterExtraField> extra, int revision,
                            LocalDateTime createAt, LocalDateTime updateAt) {
    public static CharacterView from(NovelCharacter character, List<CharacterExtraField> extra) {
        return new CharacterView(character.getId().toString(), character.getNovelId().toString(), character.getName(),
                character.getGender(), character.getAge(), character.getRoleType(), character.getIdentity(),
                character.getAppearance(), character.getPersonality(), character.getBackground(),
                extra, character.getRevision(), character.getCreateAt(), character.getUpdateAt());
    }
}
