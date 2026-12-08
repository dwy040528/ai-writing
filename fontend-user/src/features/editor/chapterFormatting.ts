import { bounds, caret, compare, documentEnd, type BodySelection, type ChapterDocument, type Paragraph, type Position } from "./chapterDocument";
import type { EditorPreferences } from "./editorPreferences";

export const legacyIndent = /^(?:[ \u3000]+)/u;
const divider = /^\s*(?:[-—–_*~～=＝·•.…・﹡＊×◆◇★☆#＃○●]\s*){3,}$/u;
const structured = /^\s*(?:#{1,6}\s|>|[●•]\s*|[-+*]\s|\d+[.)、]\s*|[一二三四五六七八九十]+、)/u;
const fenceMarker = /^\s*([\x60~])\1{2,}/u;

export function isSpecialParagraph({ text, preserve }: Paragraph) {
  if (preserve) return true;
  if (/^[ \t\u3000]*$/u.test(text)) return false;
  const indent = legacyIndent.exec(text)?.[0];
  return fenceMarker.test(text) || divider.test(text) || structured.test(text) ||
    /^[ \u3000]*\t/u.test(text) || !!indent && (indent.length > 8 || [...indent].filter((space) => space === "\u3000").length > 4);
}

export function fenceStateAfter(paragraph: Paragraph, fence: string) {
  const marker = fenceMarker.exec(paragraph.text)?.[1];
  if (!marker) return fence;
  if (!fence) return marker;
  return fence === marker ? "" : fence;
}

export function protectedParagraphs(document: ChapterDocument) {
  let fence = "";
  return document.map((paragraph) => {
    const inFence = !!fence;
    fence = fenceStateAfter(paragraph, fence);
    return inFence || isSpecialParagraph(paragraph);
  });
}

type Removal = { from: number; to: number; keep: number };
const blank = (paragraph: Paragraph) => /^[ \t\u3000]*$/u.test(paragraph.text);
const sameParagraph = (a: Paragraph, b: Paragraph) => a.text === b.text && a.after === b.after &&
  a.indent === b.indent && !!a.preserve === !!b.preserve;

export function formatChapter(document: ChapterDocument, selection: BodySelection, preferences: EditorPreferences, whole = compare(selection.anchor, selection.focus) === 0) {
  const all = bounds({ anchor: { paragraph: 0, offset: 0 }, focus: documentEnd(document) });
  const range = whole ? all : bounds(selection);
  const protectedRows = protectedParagraphs(document);
  const removals: Removal[][] = [];
  const formatted = document.map((paragraph, index) => {
    const changes: Removal[] = [];
    removals.push(changes);
    if (protectedRows[index] || index < range.start.paragraph || index > range.end.paragraph || blank(paragraph)) return paragraph;
    const from = index === range.start.paragraph ? range.start.offset : 0;
    const to = index === range.end.paragraph ? range.end.offset : paragraph.text.length;
    const full = from === 0 && to === paragraph.text.length;
    const indent = legacyIndent.exec(paragraph.text)?.[0];
    if (full && indent && paragraph.indent !== "MANUAL_OFF") changes.push({ from: 0, to: indent.length, keep: 0 });
    if (preferences.clearSpaces) {
      for (const match of paragraph.text.matchAll(/[ \u3000]+(?=\r\n|[\r\n\u2028\u2029]|$)|(?<=\p{Script=Han}) {2,}(?=\p{Script=Han})/gu)) {
        const start = match.index;
        const end = start + match[0].length;
        if (start < from || end > to || start < (indent?.length ?? 0)) continue;
        changes.push({ from: start, to: end, keep: end < paragraph.text.length && /\p{Script=Han}/u.test(paragraph.text[end]) ? 1 : 0 });
      }
    }
    const pieces: string[] = [];
    let cursor = 0;
    for (const change of changes) {
      pieces.push(paragraph.text.slice(cursor, change.from + change.keep));
      cursor = change.to;
    }
    const text = changes.length ? pieces.join("") + paragraph.text.slice(cursor) : paragraph.text;
    const next = { ...paragraph, text, indent: full && paragraph.indent === "AUTO_OFF" ? undefined : paragraph.indent };
    return sameParagraph(next, paragraph) ? paragraph : next;
  });
  const output: ChapterDocument = [];
  const indexMap: number[] = [];
  for (let index = 0; index <= document.length;) {
    const first = index;
    while (index < document.length && blank(document[index]) && !protectedRows[index] && document[index].indent !== "MANUAL_OFF") index++;
    const atStart = first === 0;
    const atEnd = index === document.length;
    const gapStart = atStart ? all.start : { paragraph: first - 1, offset: document[first - 1].text.length };
    const gapEnd = atEnd ? all.end : { paragraph: index, offset: 0 };
    const canNormalize = (!atStart || first !== index) && (!atEnd || first !== index) &&
      !protectedRows[first - 1] && !protectedRows[index] &&
      compare(range.start, gapStart) <= 0 && compare(range.end, gapEnd) >= 0;
    if (canNormalize) {
      const target = atStart || atEnd ? 0 : preferences.blankLines;
      for (let gap = 0; gap < target; gap++) {
        const old = formatted[first + gap];
        output.push(gap < index - first && !old.text && !old.indent ? old : { text: "", after: old?.after || "\n" });
      }
      const firstOutput = output.length - target;
      for (let row = first; row < index; row++) indexMap[row] = firstOutput + Math.min(row - first, target);
    } else {
      for (let row = first; row < index; row++) {
        indexMap[row] = output.length;
        output.push(formatted[row]);
      }
    }
    if (atEnd) break;
    indexMap[index] = output.length;
    output.push(formatted[index++]);
  }
  if (!output.length) output.push({ text: "", after: "" });
  const last = output.length - 1;
  if (output[last].after) output[last] = { ...output[last], after: "" };
  if (output.length === document.length && output.every((row, index) => sameParagraph(row, document[index]))) {
    return { document, selection };
  }
  function map(position: Position): Position {
    const paragraph = Math.min(indexMap[position.paragraph], output.length - 1);
    let offset = position.offset;
    for (const { from, to, keep } of removals[position.paragraph]) {
      offset -= Math.max(0, Math.min(to, position.offset) - from - keep);
    }
    return { paragraph, offset: Math.min(offset, output[paragraph].text.length) };
  }
  return { document: output, selection: { anchor: map(selection.anchor), focus: map(selection.focus) } };
}

export function formatFragment(document: ChapterDocument, preferences: EditorPreferences) {
  return formatChapter(document, caret(documentEnd(document)), preferences).document;
}

const punctuation = /\p{P}/u;
const unicodeSeparator = /\p{Z}/u;
function isWhitespace(character: string) {
  const code = character.codePointAt(0)!;
  return code >= 9 && code <= 13 || code >= 28 && code <= 31 || unicodeSeparator.test(character);
}

export function countChapterCharacters(content: string, ignorePunctuation: boolean, ignoreWhitespace: boolean) {
  let count = 0;
  for (const character of content) {
    if (ignoreWhitespace && isWhitespace(character) || ignorePunctuation && punctuation.test(character)) continue;
    count++;
  }
  return count;
}
