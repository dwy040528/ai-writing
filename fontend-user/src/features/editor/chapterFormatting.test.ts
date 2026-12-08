import { describe, expect, it } from "vitest";
import { caret, documentEnd, readDocument, selectedText, writeDocument } from "./chapterDocument";
import { defaultPreferences as defaults } from "./editorPreferences";
import { countChapterCharacters, formatChapter } from "./chapterFormatting";
import { clearVisualIndent, deleteInBody, enterParagraph, punctuationEdit } from "./chapterInput";

describe("chapter document and formatting", () => {
  it("round trips legacy breaks, emoji, soft breaks and paragraph metadata", () => {
    const content = "😀\r\n段内\u2028另起\r保留";
    const layout = { softBreaks: [0], paragraphs: [{ index: 2, indent: "MANUAL_OFF" as const, preserve: true }] };
    expect(writeDocument(readDocument(content, layout))).toEqual({ content, layout });
  });

  it("removes ordinary leading and trailing blanks, preserves separators, and is idempotent", () => {
    const document = readDocument("\r\n　　开  篇  \r\n\r\n\r\n再遇\r\n\r\n***\r\n\r\n　　末章\r\n  ");
    const preferences = { ...defaults, clearSpaces: true, blankLines: 1 };
    const result = formatChapter(document, caret(documentEnd(document)), preferences);
    expect(writeDocument(result.document).content).toBe("开 篇\r\n\r\n再遇\r\n\r\n***\r\n\r\n末章");
    expect(formatChapter(result.document, result.selection, preferences).document).toBe(result.document);
  });

  it("can insert actual blank rows between adjacent paragraphs", () => {
    const source = readDocument("甲\n乙\n丙");
    const result = formatChapter(source, caret({ paragraph: 0, offset: 0 }), { ...defaults, blankLines: 2 });
    expect(writeDocument(result.document).content).toBe("甲\n\n\n乙\n\n\n丙");
  });

  it("preserves partially selected boundaries and maps a backward selection", () => {
    const document = readDocument("　　甲  乙\n　　丙  丁 \n　　戊");
    const selection = { anchor: { paragraph: 1, offset: 7 }, focus: { paragraph: 0, offset: 3 } };
    const result = formatChapter(document, selection, { ...defaults, clearSpaces: true });
    expect(writeDocument(result.document).content).toBe("　　甲 乙\n丙 丁\n　　戊");
    expect(result.selection).toEqual({ anchor: { paragraph: 1, offset: 3 }, focus: selection.focus });
  });

  it("keeps typed no-indent, protected whitespace, and intentional soft breaks", () => {
    const source = "　原样  \n行内\n\n　　缩进";
    const document = readDocument(source, { softBreaks: [0], paragraphs: [
      { index: 0, preserve: true }, { index: 2, indent: "MANUAL_OFF" },
    ] });
    const result = formatChapter(document, caret(documentEnd(document)), { ...defaults, clearSpaces: true });
    expect(writeDocument(result.document).content).toBe(source);
    expect(writeDocument(result.document).layout.softBreaks).toEqual([0]);
  });

  it("counts visible preferences by Unicode code point", () => {
    expect(countChapterCharacters("甲， 😀\n乙", false, true)).toBe(4);
    expect(countChapterCharacters("甲， 😀\n乙", true, true)).toBe(3);
    expect(countChapterCharacters("甲， 😀\n乙", true, false)).toBe(5);
  });

  it("wraps a cross-paragraph selection without losing hard and soft breaks", () => {
    const document = readDocument("甲\n乙\n丙", { softBreaks: [0], paragraphs: [] });
    const selection = { anchor: { paragraph: 0, offset: 1 }, focus: { paragraph: 1, offset: 1 } };
    const result = punctuationEdit(document, selection, "“")!;
    expect(writeDocument(result.document)).toEqual({
      content: "甲“\n乙\n丙”", layout: { softBreaks: [0], paragraphs: [] },
    });
    expect(selectedText(result.document, result.selection)).toBe("\n乙\n丙");
  });

  it("can skip a closing punctuation and delete an emoji grapheme", () => {
    const document = readDocument("甲（👩‍💻）");
    const selection = caret({ paragraph: 0, offset: document[0].text.length - 1 });
    expect(punctuationEdit(document, selection, "）")?.selection.focus.offset).toBe(document[0].text.length);
    expect(writeDocument(deleteInBody(document, selection, true, false).document).content).toBe("甲（）");
  });

  it("handles Enter with auto-indent off and merges after a manual cancellation", () => {
    const document = readDocument("甲乙");
    const position = caret({ paragraph: 0, offset: 1 });
    const entered = enterParagraph(document, position, false);
    expect(writeDocument(entered.document)).toEqual({
      content: "甲\n乙", layout: { softBreaks: [], paragraphs: [{ index: 1, preserve: false, indent: "AUTO_OFF" }] },
    });
    const automatic = enterParagraph(document, position, true);
    const unindented = clearVisualIndent(automatic.document, automatic.selection, 2, false)!;
    expect(unindented.document[1].indent).toBe("MANUAL_OFF");
    expect(writeDocument(deleteInBody(unindented.document, unindented.selection, true, false).document).content).toBe("甲乙");
  });
});
