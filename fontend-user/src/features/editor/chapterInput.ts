import { bounds, caret, compare, replaceSelection, selectedText, textFragment, type BodySelection, type ChapterDocument } from "./chapterDocument";
import { legacyIndent } from "./chapterFormatting";

const pairs = new Map([
  ["“", "”"], ["‘", "’"], ["「", "」"], ["『", "』"], ["《", "》"], ["〈", "〉"],
  ["（", "）"], ["【", "】"], ["［", "］"], ["｛", "｝"], ["(", ")"], ["[", "]"], ["{", "}"],
  ['"', '"'], ["'", "'"],
]);
const closers = new Set(pairs.values());

export function punctuationEdit(document: ChapterDocument, selection: BodySelection, text: string) {
  if (!pairs.has(text) && !closers.has(text)) return;
  const { start, end } = bounds(selection);
  const collapsed = compare(start, end) === 0;
  if (collapsed && closers.has(text) && document[start.paragraph].text.startsWith(text, start.offset)) {
    return { document, selection: caret({ ...start, offset: start.offset + text.length }) };
  }
  const closer = pairs.get(text);
  if (!closer || text === "'" && collapsed && /\p{L}$/u.test(document[start.paragraph].text.slice(0, start.offset))) return;
  if (!collapsed && start.paragraph !== end.paragraph) {
    const after = replaceSelection(document, caret(end), textFragment(closer));
    const before = replaceSelection(after.document, caret(start), textFragment(text));
    const addedStart = { ...start, offset: start.offset + text.length };
    return { document: before.document, selection: compare(selection.anchor, selection.focus) <= 0
      ? { anchor: addedStart, focus: end } : { anchor: end, focus: addedStart } };
  }
  const inside = selectedText(document, selection);
  const edit = replaceSelection(document, selection, textFragment(text + inside + closer));
  const insideStart = { ...start, offset: start.offset + text.length };
  const insideEnd = { ...insideStart, offset: insideStart.offset + inside.length };
  return { document: edit.document, selection: compare(selection.anchor, selection.focus) <= 0
    ? { anchor: insideStart, focus: insideEnd } : { anchor: insideEnd, focus: insideStart } };
}

export function enterParagraph(document: ChapterDocument, selection: BodySelection, autoIndent: boolean) {
  return replaceSelection(document, selection, [
    { text: "", after: "\n" },
    { text: "", after: "", indent: autoIndent ? undefined : "AUTO_OFF" },
  ]);
}

export function clearVisualIndent(document: ChapterDocument, selection: BodySelection, indent: number, protectedRow: boolean) {
  const { anchor, focus } = selection;
  const paragraph = document[anchor.paragraph];
  if (!indent || anchor.offset !== 0 || compare(anchor, focus) !== 0 ||
      paragraph.indent || protectedRow || legacyIndent.test(paragraph.text)) return;
  const next = document.slice();
  next[anchor.paragraph] = { ...paragraph, indent: "MANUAL_OFF" };
  return { document: next, selection };
}

const graphemes = new Intl.Segmenter(undefined, { granularity: "grapheme" });

/** 处理选区删除和段落合并，单字符删除以字素为单位，避免拆开组合字符。 */
export function deleteInBody(document: ChapterDocument, selection: BodySelection, backward: boolean, byWord: boolean) {
  const { start, end } = bounds(selection);
  if (compare(start, end) !== 0) return replaceSelection(document, selection, textFragment(""));
  const { paragraph, offset } = start;
  const text = document[paragraph].text;
  if (backward && offset === 0) {
    if (!paragraph) return { document, selection };
    return replaceSelection(document, {
      anchor: { paragraph: paragraph - 1, offset: document[paragraph - 1].text.length }, focus: start,
    }, textFragment(""));
  }
  if (!backward && offset === text.length) {
    if (paragraph === document.length - 1) return { document, selection };
    return replaceSelection(document, {
      anchor: start, focus: { paragraph: paragraph + 1, offset: 0 },
    }, textFragment(""));
  }
  const segment = graphemes.segment(text).containing(backward ? offset - 1 : offset);
  const word = backward ? /(?:[^\s]+[ \t]*|[ \t]+)$/u.exec(text.slice(0, offset)) : /^(?:[ \t]*[^\s]+|[ \t]+)/u.exec(text.slice(offset));
  const distance = byWord && word ? word[0].length : 0;
  const edge = backward ? distance ? offset - distance : segment!.index
    : distance ? offset + distance : segment!.index + segment!.segment.length;
  return replaceSelection(document, { anchor: start, focus: { paragraph, offset: edge } }, textFragment(""));
}
