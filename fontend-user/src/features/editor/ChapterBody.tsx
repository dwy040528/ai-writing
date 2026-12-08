import { useEffect, useImperativeHandle, useLayoutEffect, useRef, useState, type Ref } from "react";
import type { ChapterLayout } from "../novel/chapterApi";
import { ContextMenu, type MenuPosition } from "../../shared/ui/ContextMenu";
import { bounds, caret, compare, documentEnd, readDocument, replaceSelection, sameLayout, selectedText, textFragment, writeDocument,
  type BodySelection, type ChapterDocument } from "./chapterDocument";
import { formatChapter, formatFragment, isSpecialParagraph } from "./chapterFormatting";
import { readClipboard } from "./chapterClipboard";
import { clearVisualIndent, deleteInBody, enterParagraph, punctuationEdit } from "./chapterInput";
import { paintBody, readBodySelection, readNativeBody, reconcileNativeBody, restoreBodySelection, scrollBodyCaretIntoView } from "./chapterBodyDom";
import type { EditorPreferences } from "./editorPreferences";

type Draft = ReturnType<typeof writeDocument>;
type Snapshot = { document: ChapterDocument; selection: BodySelection };
export type InsertionTarget = { instance: string; epoch: number; range: BodySelection; append: boolean };
export interface ChapterBodyHandle {
  format: () => void;
  prepareInsertion: () => InsertionTarget | undefined;
  insertGenerated: (text: string, target: InsertionTarget) => string | undefined;
}

interface Props {
  bodyRef: Ref<ChapterBodyHandle>;
  content: string;
  layout?: ChapterLayout | null;
  readOnly: boolean;
  preferences: EditorPreferences;
  onEdit: (draft: Draft) => void;
}

const startOfBody = { paragraph: 0, offset: 0 };
const sameSelection = (a: BodySelection, b: BodySelection) => compare(a.anchor, b.anchor) === 0 && compare(a.focus, b.focus) === 0;
const hasBodyFocus = (node: HTMLElement) => node.contains(document.activeElement);
const maxBodyBytes = 1_000_000;
const maxHistory = 60;

interface HistoryEntry {
  before: Snapshot;
  after: Snapshot;
  kind: string;
  at: number;
}

/** 管理正文模型、浏览器选区与撤销记录，把编辑结果交给工作台保存。 */
export function ChapterBody({ bodyRef, content, layout, readOnly, preferences, onEdit }: Props) {
  const root = useRef<HTMLDivElement>(null);
  const latest = useRef({ readOnly, preferences, onEdit });
  useLayoutEffect(() => { latest.current = { readOnly, preferences, onEdit }; });
  const current = useRef<Snapshot>({ document: [], selection: caret(startOfBody) });
  const synchronized = useRef<{ content: string; layout?: ChapterLayout | null }>(undefined);
  const seenSelection = useRef(false);
  const [instance] = useState(() => crypto.randomUUID());
  const epoch = useRef(0);
  const composing = useRef<Snapshot>(undefined);
  const nativeBefore = useRef<Snapshot>(undefined);
  const history = useRef<{ undo: HistoryEntry[]; redo: HistoryEntry[] }>({ undo: [], redo: [] });
  const [menu, setMenu] = useState<(MenuPosition & { marked: boolean }) | null>(null);

  useLayoutEffect(() => {
    const node = root.current!;
    const previous = synchronized.current;
    if (previous?.content === content && sameLayout(previous.layout, layout)) return;
    const body = readDocument(content, layout);
    synchronized.current = { content, layout };
    const atEnd = !previous && latest.current.preferences.openAtEnd;
    current.current = { document: body, selection: caret(atEnd ? documentEnd(body) : startOfBody) };
    seenSelection.current = false;
    composing.current = undefined;
    history.current = { undo: [], redo: [] };
    epoch.current++;
    paintBody(node, body);
    node.scrollTop = atEnd ? node.scrollHeight : 0;
  }, [content, layout]);

  function selection() {
    const node = root.current!;
    const live = hasBodyFocus(node) ? readBodySelection(node) : undefined;
    if (live) {
      current.current.selection = live;
      seenSelection.current = true;
    }
    return current.current.selection;
  }

  // 将本次编辑同步到正文 DOM、撤销记录和工作台草稿。
  function change(before: Snapshot, after: Snapshot, kind: string, native = false, focus = true) {
    const node = root.current!;
    current.current = after;
    seenSelection.current = true;
    if (after.document !== before.document) {
      const draft = writeDocument(after.document);
      const saved = synchronized.current!;
      if (draft.content !== saved.content || !sameLayout(draft.layout, saved.layout)) {
        const past = history.current.undo;
        const entry = past.at(-1);
        const now = performance.now();
        if (entry && entry.kind === kind && (kind === "typing" || kind === "deleting") &&
            now - entry.at < 700 && sameSelection(entry.after.selection, before.selection)) {
          entry.after = after;
          entry.at = now;
        } else {
          past.push({ before, after, kind, at: now });
          if (past.length > maxHistory) past.shift();
        }
        history.current.redo = [];
        synchronized.current = draft;
        epoch.current++;
        latest.current.onEdit(draft);
      }
      if (native) reconcileNativeBody(node, after.document);
      else paintBody(node, after.document, before.document);
    }
    if (focus) {
      restoreBodySelection(node, after.selection);
      if (kind !== "format") scrollBodyCaretIntoView(node);
    }
  }

  function undo(redo: boolean) {
    const node = root.current!;
    const source = redo ? history.current.redo : history.current.undo;
    const destination = redo ? history.current.undo : history.current.redo;
    const entry = source.pop();
    if (!entry) return;
    destination.push(entry);
    const next = redo ? entry.after : entry.before;
    paintBody(node, next.document, current.current.document);
    current.current = next;
    seenSelection.current = true;
    restoreBodySelection(node, next.selection);
    epoch.current++;
    const draft = writeDocument(next.document);
    synchronized.current = draft;
    latest.current.onEdit(draft);
  }

  function blocked() {
    return latest.current.readOnly || !!composing.current;
  }

  // 采纳确认时复核编辑器实例、编辑版本和选区，避免将回复写入过期位置。
  useImperativeHandle(bodyRef, () => ({
    format() {
      if (blocked()) return;
      const before = { document: current.current.document, selection: selection() };
      const after = formatChapter(before.document, before.selection, latest.current.preferences);
      if (after.document !== before.document) {
        root.current!.focus({ preventScroll: true });
        change(before, after, "format");
      }
    },
    prepareInsertion() {
      if (blocked()) return;
      const range = selection();
      return {
        instance, epoch: epoch.current, range: seenSelection.current ? range : caret(documentEnd(current.current.document)),
        append: !seenSelection.current,
      };
    },
    insertGenerated(text, target) {
      if (blocked() || target.instance !== instance || target.epoch !== epoch.current ||
        (target.append ? seenSelection.current : !sameSelection(target.range, selection()))) return "章节或选区已变化，请重新选择采纳位置";
      const before = { document: current.current.document, selection: target.range };
      const fragment = formatFragment(readDocument(text), latest.current.preferences);
      if (fragment.length === 1 && !fragment[0].text) return "回复没有可写入的正文";
      const after = replaceSelection(before.document, before.selection, fragment);
      if (new TextEncoder().encode(writeDocument(after.document).content).length > maxBodyBytes) return "采纳后正文会超过 100 万字节";
      change(before, after, "adopt", false, hasBodyFocus(root.current!));
    },
  }));

  useEffect(() => {
    const node = root.current!;
    const select = () => { if (!composing.current && hasBodyFocus(node)) selection(); };
    const snapshot = (): Snapshot => ({ document: current.current.document, selection: selection() });

    function beforeInput(event: InputEvent) {
      if (latest.current.readOnly) { event.preventDefault(); return; }
      if (composing.current || event.isComposing) return;
      const before = snapshot();
      const { document, selection: selected } = before;
      const preferences = latest.current.preferences;
      let after: Snapshot | undefined;
      let kind = event.inputType;
      switch (kind) {
        case "insertParagraph": after = enterParagraph(document, selected, preferences.autoIndent); break;
        case "insertLineBreak": after = replaceSelection(document, selected, textFragment("\n")); break;
        case "insertText":
        case "insertReplacementText":
          if (event.data == null) break;
          if (preferences.pairPunctuation && kind === "insertText") {
            after = punctuationEdit(document, selected, event.data);
            if (after) { kind = "punctuation"; break; }
          }
          after = replaceSelection(document, selected, readDocument(event.data));
          kind = "typing";
          break;
        case "deleteContentBackward":
        case "deleteContentForward":
        case "deleteWordBackward":
        case "deleteWordForward": {
          const row = document[selected.anchor.paragraph];
          if (kind === "deleteContentBackward") {
            const inFence = node.children[selected.anchor.paragraph]?.hasAttribute("data-in-fence") === true;
            after = clearVisualIndent(document, selected, preferences.indent, inFence || isSpecialParagraph(row));
          }
          if (after) { kind = "indent"; break; }
          after = deleteInBody(document, selected, kind.endsWith("Backward"), kind.startsWith("deleteWord"));
          kind = "deleting";
          break;
        }
        case "deleteByCut":
        case "deleteByDrag":
        case "deleteContent":
          after = replaceSelection(document, selected, textFragment(""));
          break;
        case "historyUndo":
        case "historyRedo":
          if (event.cancelable) { event.preventDefault(); undo(kind === "historyRedo"); }
          return;
      }
      if (!after || !event.cancelable) { nativeBefore.current = before; return; }
      event.preventDefault();
      change(before, after, kind);
    }

    function readNative(before: Snapshot) {
      const body = readNativeBody(node);
      const position = readBodySelection(node) ?? caret(documentEnd(body));
      change(before, { document: body, selection: position }, "native", true, hasBodyFocus(node));
    }

    function onInput() {
      if (composing.current) return;
      const before = nativeBefore.current ?? current.current;
      nativeBefore.current = undefined;
      readNative(before);
    }

    function compositionStart() {
      composing.current = snapshot();
      node.dataset.empty = "false";
    }

    // 等浏览器提交输入法结果，再把原生 DOM 读回正文模型。
    function compositionEnd() {
      const before = composing.current;
      if (!before) return;
      queueMicrotask(() => {
        if (composing.current !== before || !node.isConnected) return;
        composing.current = undefined;
        nativeBefore.current = undefined;
        readNative(before);
      });
    }

    function keyDown(event: KeyboardEvent) {
      if (blocked() || event.isComposing || event.keyCode === 229 || event.altKey || !(event.ctrlKey || event.metaKey)) return;
      const key = event.key.toLowerCase();
      if (key !== "z" && key !== "y") return;
      event.preventDefault();
      undo(key === "y" || event.shiftKey);
    }

    function paste(event: ClipboardEvent) {
      event.preventDefault();
      if (blocked() || !event.clipboardData) return;
      const before = snapshot();
      const fragment = readClipboard(event.clipboardData, latest.current.preferences.plainPaste);
      if (fragment.length === 1 && !fragment[0].text) return;
      change(before, replaceSelection(before.document, before.selection, fragment), "paste");
    }

    function copy(event: ClipboardEvent) {
      const before = snapshot();
      const { start, end } = bounds(before.selection);
      if (compare(start, end) === 0 || !event.clipboardData) return;
      event.preventDefault();
      event.clipboardData.setData("text/plain", selectedText(before.document, before.selection));
      if (event.type === "cut" && !blocked()) {
        change(before, replaceSelection(before.document, before.selection, textFragment("")), "cut");
      }
    }

    function drop(event: DragEvent) {
      event.preventDefault();
      if (blocked() || !event.dataTransfer) return;
      const range = document.caretRangeFromPoint(event.clientX, event.clientY);
      if (!range || !node.contains(range.startContainer)) return;
      document.getSelection()?.setBaseAndExtent(range.startContainer, range.startOffset, range.startContainer, range.startOffset);
      const before = snapshot();
      const fragment = readClipboard(event.dataTransfer, latest.current.preferences.plainPaste);
      if (fragment.length === 1 && !fragment[0].text) return;
      change(before, replaceSelection(before.document, before.selection, fragment), "paste");
    }

    document.addEventListener("selectionchange", select);
    node.addEventListener("beforeinput", beforeInput);
    node.addEventListener("input", onInput);
    node.addEventListener("compositionstart", compositionStart);
    node.addEventListener("compositionend", compositionEnd);
    node.addEventListener("keydown", keyDown);
    node.addEventListener("paste", paste);
    node.addEventListener("copy", copy);
    node.addEventListener("cut", copy);
    node.addEventListener("drop", drop);
    return () => {
      document.removeEventListener("selectionchange", select);
      node.removeEventListener("beforeinput", beforeInput);
      node.removeEventListener("input", onInput);
      node.removeEventListener("compositionstart", compositionStart);
      node.removeEventListener("compositionend", compositionEnd);
      node.removeEventListener("keydown", keyDown);
      node.removeEventListener("paste", paste);
      node.removeEventListener("copy", copy);
      node.removeEventListener("cut", copy);
      node.removeEventListener("drop", drop);
    };
    // The native listeners use refs for the latest draft, preferences and callback.
  }, []);
  return <>
    <div className="chapter-body" ref={root} role="textbox" aria-label="章节正文" aria-multiline="true" aria-readonly={readOnly}
      data-placeholder="开始写下你的故事…" contentEditable={!readOnly} spellCheck={false} tabIndex={0}
      onFocus={() => {
        const node = root.current!;
        if (!readBodySelection(node)) restoreBodySelection(node, current.current.selection);
      }}
      onContextMenu={(event) => {
        if (blocked()) return;
        event.preventDefault();
        const index = selection().focus.paragraph;
        setMenu({ x: event.clientX, y: event.clientY, opener: root.current, marked: !!current.current.document[index]?.preserve });
      }} />
    {menu && <ContextMenu position={menu} label="正文排版" onClose={(restore) => {
      setMenu(null);
      if (restore) {
        root.current!.focus({ preventScroll: true });
        restoreBodySelection(root.current!, current.current.selection);
      }
    }} items={[{ label: menu.marked ? "取消保留本段原排版" : "保留本段原排版", action: () => {
      setMenu(null);
      if (blocked()) return;
      const before = current.current;
      const index = before.selection.focus.paragraph;
      const next = before.document.slice();
      next[index] = { ...next[index], preserve: !next[index].preserve };
      root.current!.focus({ preventScroll: true });
      change(before, { document: next, selection: before.selection }, "protect");
    } }]} />}
  </>;
}
