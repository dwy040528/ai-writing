import type { BodySelection, ChapterDocument, Paragraph, Position } from "./chapterDocument";
import { fenceStateAfter, legacyIndent, isSpecialParagraph } from "./chapterFormatting";

const managedRows = new WeakMap<Node, Paragraph>();
const rowFences = new WeakMap<Node, string>();

function syncRowStyle(row: HTMLElement, paragraph: Paragraph, fence: string) {
  row.toggleAttribute("data-in-fence", !!fence);
  row.toggleAttribute("data-unindented", !!fence || !!paragraph.indent || legacyIndent.test(paragraph.text) || isSpecialParagraph(paragraph));
  const after = fenceStateAfter(paragraph, fence);
  rowFences.set(row, after);
  return after;
}

function makeRow(paragraph: Paragraph, fence: string) {
  const row = document.createElement("div");
  managedRows.set(row, paragraph);
  syncRowStyle(row, paragraph, fence);
  if (paragraph.text) row.append(document.createTextNode(paragraph.text));
  if (!paragraph.text || /[\r\n\u2028\u2029]$/u.test(paragraph.text)) {
    const placeholder = document.createElement("br");
    placeholder.dataset.placeholder = "";
    row.append(placeholder);
  }
  return row;
}

/** 复用内容未变的段落节点，并将代码围栏状态传递到受影响的后续段落。 */
export function paintBody(root: HTMLElement, next: ChapterDocument, previous?: ChapterDocument) {
  let first = 0;
  let tail = 0;
  if (previous) {
    while (first < Math.min(previous.length, next.length) && previous[first] === next[first]) first++;
    while (tail < Math.min(previous.length, next.length) - first &&
      previous[previous.length - 1 - tail] === next[next.length - 1 - tail]) tail++;
  }
  const fragment = document.createDocumentFragment();
  let fence = first ? rowFences.get(root.childNodes[first - 1]) ?? "" : "";
  for (let index = first; index < next.length - tail; index++) {
    const row = makeRow(next[index], fence);
    fence = rowFences.get(row)!;
    fragment.append(row);
  }
  if (previous) {
    for (let count = previous.length - first - tail; count > 0; count--) root.childNodes[first]?.remove();
    root.insertBefore(fragment, root.childNodes[first] ?? null);
  } else {
    root.replaceChildren(fragment);
  }
  for (let index = next.length - tail; index < next.length; index++) {
    const row = root.children[index] as HTMLElement;
    const oldFence = rowFences.get(row);
    fence = syncRowStyle(row, next[index], fence);
    if (oldFence === fence) break;
  }
  root.dataset.empty = String(next.length === 1 && next[0].text === "");
}

export function reconcileNativeBody(root: HTMLElement, next: ChapterDocument) {
  if (root.childNodes.length !== next.length) { paintBody(root, next); return; }
  let fence = "";
  next.forEach((paragraph, index) => {
    const existing = root.childNodes[index];
    if (existing instanceof HTMLDivElement && managedRows.get(existing) === paragraph) {
      fence = syncRowStyle(existing, paragraph, fence);
    } else {
      const row = makeRow(paragraph, fence);
      root.replaceChild(row, existing);
      fence = rowFences.get(row)!;
    }
  });
  root.dataset.empty = String(next.length === 1 && next[0].text === "");
}

export function readBodySelection(root: HTMLElement): BodySelection | undefined {
  const selection = root.ownerDocument.getSelection();
  if (!selection?.anchorNode || !selection.focusNode) return;
  const anchor = position(selection.anchorNode, selection.anchorOffset);
  const focus = position(selection.focusNode, selection.focusOffset);
  if (anchor && focus) return { anchor, focus };

  function position(node: Node, offset: number): Position | undefined {
    if (!root.contains(node) || !root.childNodes.length) return;
    if (node === root) {
      const paragraph = Math.min(offset, root.childNodes.length - 1);
      return { paragraph, offset: offset > paragraph ? length(root.childNodes[paragraph]) : 0 };
    }
    let row = node;
    while (row.parentNode && row.parentNode !== root) row = row.parentNode;
    const paragraph = Array.prototype.indexOf.call(root.childNodes, row) as number;
    if (paragraph < 0) return;
    if (node.nodeType === Node.TEXT_NODE && row.firstChild === node) return { paragraph, offset };
    const range = document.createRange();
    range.selectNodeContents(row);
    range.setEnd(node, offset);
    return { paragraph, offset: length(range.cloneContents()) };
  }
}

export function restoreBodySelection(root: HTMLElement, selection: BodySelection) {
  const anchor = point(selection.anchor);
  const focus = point(selection.focus);
  root.ownerDocument.getSelection()?.setBaseAndExtent(anchor.node, anchor.offset, focus.node, focus.offset);

  function point(position: Position) {
    const row = root.childNodes[position.paragraph];
    const text = row?.firstChild;
    if (text?.nodeType === Node.TEXT_NODE) return { node: text, offset: Math.min(position.offset, text.textContent!.length) };
    return { node: row ?? root, offset: 0 };
  }
}

export function scrollBodyCaretIntoView(root: HTMLElement) {
  const selection = root.ownerDocument.getSelection();
  if (!selection?.focusNode || !root.contains(selection.focusNode)) return;
  const range = document.createRange();
  range.setStart(selection.focusNode, selection.focusOffset);
  range.collapse(true);
  const caret = range.getClientRects()[0] ??
    (selection.focusNode instanceof Element ? selection.focusNode.getBoundingClientRect() : undefined);
  if (!caret) return;
  const viewport = root.getBoundingClientRect();
  if (caret.bottom > viewport.bottom) root.scrollTop += caret.bottom - viewport.bottom;
  else if (caret.top < viewport.top) root.scrollTop -= viewport.top - caret.top;
}

function inlineText(node: Node): string {
  if (node.nodeType === Node.TEXT_NODE) return node.textContent ?? "";
  if (node instanceof HTMLBRElement) return node.hasAttribute("data-placeholder") ? "" : "\n";
  return Array.from(node.childNodes, inlineText).join("");
}

function length(node: Node) {
  return inlineText(node).length;
}

/** 读取输入法或原生编辑修改后的 DOM，并尽量保留已有的段落元数据。 */
export function readNativeBody(root: HTMLElement): ChapterDocument {
  const rows = Array.from(root.childNodes, (node, index) => {
    const before = managedRows.get(node);
    const text = inlineText(node);
    const after = index === root.childNodes.length - 1 ? "" : before?.after || "\n";
    const placeholder = !text || /[\r\n\u2028\u2029]$/u.test(text);
    const canonical = node.childNodes.length === Number(!!text) + Number(placeholder) &&
      (!text || node.firstChild?.nodeType === Node.TEXT_NODE) &&
      (!placeholder || node.lastChild instanceof HTMLBRElement && node.lastChild.hasAttribute("data-placeholder"));
    return before && canonical && before.text === text && before.after === after ? before : { ...before, text, after };
  });
  return rows.length ? rows : [{ text: "", after: "" }];
}
