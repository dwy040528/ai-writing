import type { ChapterLayout, ChapterParagraphLayout } from "../novel/chapterApi";

/** text 可包含软换行，after 保留原文的段间分隔符。 */
export interface Paragraph {
  text: string;
  after: string;
  indent?: ChapterParagraphLayout["indent"];
  preserve?: boolean;
}
export type ChapterDocument = Paragraph[];
export interface Position { paragraph: number; offset: number }
export interface BodySelection { anchor: Position; focus: Position }

const lineBreak = /\r\n|[\r\n\u2028\u2029]/g;

export function readDocument(content: string, layout?: ChapterLayout | null): ChapterDocument {
  const soft = new Set(layout?.softBreaks);
  const styles = new Map(layout?.paragraphs.map((style) => [style.index, style]));
  const paragraphs: ChapterDocument = [];
  let start = 0;
  let index = 0;
  for (const match of content.matchAll(lineBreak)) {
    if (!soft.has(index)) {
      paragraphs.push({ text: content.slice(start, match.index), after: match[0] });
      start = match.index + match[0].length;
    }
    index++;
  }
  paragraphs.push({ text: content.slice(start), after: "" });
  for (const [number, style] of styles) {
    const paragraph = paragraphs[number];
    if (paragraph) {
      paragraph.indent = style.indent ?? undefined;
      paragraph.preserve = style.preserve || undefined;
    }
  }
  return paragraphs;
}

/** 将内部段落模型还原为纯文本和独立排版元数据，保留原换行字符。 */
export function writeDocument(document: ChapterDocument): { content: string; layout: ChapterLayout } {
  const content: string[] = [];
  const softBreaks: number[] = [];
  const paragraphs: ChapterParagraphLayout[] = [];
  let breakIndex = 0;
  document.forEach((paragraph, index) => {
    content.push(paragraph.text, paragraph.after);
    lineBreak.lastIndex = 0;
    while (lineBreak.test(paragraph.text)) softBreaks.push(breakIndex++);
    if (paragraph.after) breakIndex++;
    if (paragraph.indent || paragraph.preserve) paragraphs.push({
      index, ...(paragraph.indent ? { indent: paragraph.indent } : {}), preserve: !!paragraph.preserve,
    });
  });
  return { content: content.join(""), layout: { softBreaks, paragraphs } };
}

export function sameLayout(a?: ChapterLayout | null, b?: ChapterLayout | null) {
  const left = a?.softBreaks ?? [];
  const right = b?.softBreaks ?? [];
  const leftStyles = a?.paragraphs ?? [];
  const rightStyles = b?.paragraphs ?? [];
  return left.length === right.length && left.every((value, index) => value === right[index]) &&
    leftStyles.length === rightStyles.length && leftStyles.every((value, index) => {
      const other = rightStyles[index];
      return value.index === other.index && (value.indent ?? null) === (other.indent ?? null) && !!value.preserve === !!other.preserve;
    });
}

export function compare(a: Position, b: Position) {
  return a.paragraph - b.paragraph || a.offset - b.offset;
}

export function bounds(selection: BodySelection) {
  const { anchor, focus } = selection;
  return compare(anchor, focus) <= 0 ? { start: anchor, end: focus } : { start: focus, end: anchor };
}

export function caret(position: Position): BodySelection {
  return { anchor: position, focus: position };
}

export function documentEnd(document: ChapterDocument): Position {
  return { paragraph: document.length - 1, offset: document[document.length - 1].text.length };
}

export function selectedText(document: ChapterDocument, selection: BodySelection) {
  const { start, end } = bounds(selection);
  if (start.paragraph === end.paragraph) return document[start.paragraph].text.slice(start.offset, end.offset);
  return document.slice(start.paragraph, end.paragraph + 1).map((paragraph, index, selected) => {
    if (index === 0) return paragraph.text.slice(start.offset) + paragraph.after;
    if (index === selected.length - 1) return paragraph.text.slice(0, end.offset);
    return paragraph.text + paragraph.after;
  }).join("");
}

export function replaceSelection(document: ChapterDocument, selection: BodySelection, inserted: ChapterDocument) {
  const { start, end } = bounds(selection);
  const left = document[start.paragraph];
  const right = document[end.paragraph];
  const prefix = left.text.slice(0, start.offset);
  const suffix = right.text.slice(end.offset);
  const replacement = inserted.slice();
  const first = replacement[0];
  const lastIndex = replacement.length - 1;
  const last = replacement[lastIndex];
  if (lastIndex === 0) {
    const style = start.paragraph !== end.paragraph && !prefix && !first.text ? right : left;
    replacement[0] = { ...style, text: prefix + first.text + suffix, after: right.after };
  } else {
    replacement[0] = { ...left, text: prefix + first.text, after: first.after };
    const style = start.paragraph !== end.paragraph && end.offset === 0 && !last.text ? right : last;
    replacement[lastIndex] = { ...style, text: last.text + suffix, after: right.after };
  }
  const next = document.slice(0, start.paragraph).concat(replacement, document.slice(end.paragraph + 1));
  return { document: next, selection: caret({
    paragraph: start.paragraph + lastIndex,
    offset: last.text.length + (lastIndex === 0 ? prefix.length : 0),
  }) };
}

export function textFragment(text: string): ChapterDocument {
  return [{ text, after: "" }];
}
