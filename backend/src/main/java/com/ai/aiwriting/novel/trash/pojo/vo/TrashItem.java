package com.ai.aiwriting.novel.trash.pojo.vo;

import java.time.LocalDateTime;

public record TrashItem(String type, String id, String name, LocalDateTime trashedAt) {
    public static TrashItem from(TrashResource resource) {
        return new TrashItem(resource.getType(), resource.getId().toString(),
                resource.getName(), resource.getTrashedAt());
    }
}
