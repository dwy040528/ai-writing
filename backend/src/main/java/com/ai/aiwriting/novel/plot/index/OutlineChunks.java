package com.ai.aiwriting.novel.plot.index;

import com.ai.aiwriting.novel.plot.pojo.po.PlotOutline;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/** 根据大纲生成分段和内容摘要，供索引写入与检索校验共用。 */
public record OutlineChunks(String title, String hash, List<String> passages) {
    public static final String SOURCE_TYPE = "outline";
    private static final int CHUNK_SIZE = 1000;

    public static OutlineChunks from(PlotOutline outline) {
        String title = outline.getTitle();
        String content = Objects.toString(outline.getContent(), "");
        String hash = sourceHash(outline.getType().name(), title, content);
        return new OutlineChunks(title.strip(), hash, split(content.strip()));
    }

    public String embeddingText(int index) {
        String passage = passages.get(index);
        return passage.isEmpty() ? title : title + "\n" + passage;
    }

    private static List<String> split(String content) {
        if (content.isEmpty()) return List.of("");

        List<String> passages = new ArrayList<>();
        for (int start = 0; start < content.length();) {
            int end = Math.min(start + CHUNK_SIZE, content.length());
            if (end < content.length() && Character.isHighSurrogate(content.charAt(end - 1))) end--;
            String passage = content.substring(start, end).strip();
            if (!passage.isEmpty()) passages.add(passage);
            start = end;
        }
        return passages;
    }

    private static String sourceHash(String type, String title, String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update((type + ":" + title.length() + ":" + title).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest.digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }
}
