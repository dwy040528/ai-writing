package com.ai.aiwriting.novel.plot.pojo.dto;

import com.fasterxml.jackson.annotation.JsonSetter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

import java.util.EnumSet;
import java.util.List;

/** 记录请求中出现的字段，以区分保留原值与传入 null 清空。 */
@Getter
public class UpdateCharacterRequest {
    public enum Field { NAME, GENDER, AGE, ROLE_TYPE, IDENTITY, APPEARANCE, PERSONALITY, BACKGROUND, EXTRA }

    @Getter(AccessLevel.NONE)
    private final EnumSet<Field> submitted = EnumSet.noneOf(Field.class);
    @Setter @NotNull @PositiveOrZero
    private Integer revision;
    @Size(max = 100)
    private String name;
    @Size(max = 20)
    private String gender;
    @Size(max = 50)
    private String age;
    @Min(0) @Max(3)
    private Integer roleType;
    @Size(max = 200)
    private String identity;
    @Size(max = 16000)
    private String appearance;
    @Size(max = 16000)
    private String personality;
    @Size(max = 16000)
    private String background;
    @Size(max = 50)
    private List<@NotNull @Valid CharacterExtraField> extra;

    public boolean includes(Field field) {
        return submitted.contains(field);
    }

    public boolean hasChanges() {
        return !submitted.isEmpty();
    }

    @JsonSetter public void setName(String name) {
        submitted.add(Field.NAME);
        this.name = name;
    }

    @JsonSetter public void setGender(String gender) {
        submitted.add(Field.GENDER);
        this.gender = gender;
    }

    @JsonSetter public void setAge(String age) {
        submitted.add(Field.AGE);
        this.age = age;
    }

    @JsonSetter public void setRoleType(Integer roleType) {
        submitted.add(Field.ROLE_TYPE);
        this.roleType = roleType;
    }

    @JsonSetter public void setIdentity(String identity) {
        submitted.add(Field.IDENTITY);
        this.identity = identity;
    }

    @JsonSetter public void setAppearance(String appearance) {
        submitted.add(Field.APPEARANCE);
        this.appearance = appearance;
    }

    @JsonSetter public void setPersonality(String personality) {
        submitted.add(Field.PERSONALITY);
        this.personality = personality;
    }

    @JsonSetter public void setBackground(String background) {
        submitted.add(Field.BACKGROUND);
        this.background = background;
    }

    @JsonSetter public void setExtra(List<CharacterExtraField> extra) {
        submitted.add(Field.EXTRA);
        this.extra = extra;
    }
}
