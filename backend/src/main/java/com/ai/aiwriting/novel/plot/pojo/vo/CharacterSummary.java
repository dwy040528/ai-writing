package com.ai.aiwriting.novel.plot.pojo.vo;

import com.ai.aiwriting.novel.plot.pojo.po.NovelCharacter;

public record CharacterSummary(String id, String name, String gender, String age, int roleType, String identity) {
    public static CharacterSummary from(NovelCharacter character) {
        return new CharacterSummary(character.getId().toString(), character.getName(), character.getGender(),
                character.getAge(), character.getRoleType(), character.getIdentity());
    }
}
