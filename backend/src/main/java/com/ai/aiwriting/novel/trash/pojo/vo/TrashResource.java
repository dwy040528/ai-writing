package com.ai.aiwriting.novel.trash.pojo.vo;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class TrashResource {
    private Long id;
    private String type;
    private String name;
    private Long parentId;
    private LocalDateTime trashedAt;
}
