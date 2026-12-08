package com.ai.aiwriting.novel.chapter.pojo.dto;

import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 保存正文的排版元数据。软换行按原文中的换行序号定位，段落样式按排除软换行后形成的段落编号定位，均从零开始。 */
public record ChapterLayout(List<Integer> softBreaks, List<Paragraph> paragraphs) {
    private static final Pattern LINE_BREAK = Pattern.compile("\\r\\n|[\\r\\n\\u2028\\u2029]");

    public enum Indent { MANUAL_OFF, AUTO_OFF }

    public record Paragraph(Integer index, Indent indent, boolean preserve) {}

    /** 校验下标能否对应当前正文，并按位置排序后保存。空排版统一记为 null。 */
    public ChapterLayout checked(String content) {
        List<Integer> soft = softBreaks == null ? List.of() : softBreaks;
        List<Paragraph> styles = paragraphs == null ? List.of() : paragraphs;
        if (soft.isEmpty() && styles.isEmpty()) return null;
        int breaks = 0;
        Matcher matcher = LINE_BREAK.matcher(content);
        while (matcher.find()) breaks++;
        Set<Integer> seen = new HashSet<>();
        for (Integer index : soft) checkIndex(index, breaks, seen);
        int paragraphCount = breaks - soft.size() + 1;
        seen.clear();
        for (Paragraph paragraph : styles) {
            if (paragraph == null || (paragraph.indent() == null && !paragraph.preserve())) {
                throw new BizException(CommonErrorCode.PARAM_INVALID);
            }
            checkIndex(paragraph.index(), paragraphCount, seen);
        }
        return new ChapterLayout(soft.stream().sorted().toList(),
                styles.stream().sorted(Comparator.comparing(Paragraph::index)).toList());
    }

    private static void checkIndex(Integer index, int limit, Set<Integer> seen) {
        if (index == null || index < 0 || index >= limit || !seen.add(index)) {
            throw new BizException(CommonErrorCode.PARAM_INVALID);
        }
    }
}
