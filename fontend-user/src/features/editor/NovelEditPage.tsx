import { useCallback, useDeferredValue, useEffect, useLayoutEffect, useMemo, useRef, useState, type CSSProperties } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Link, useBlocker, useParams } from "react-router-dom";
import { useAuth } from "../auth";
import { getNovel, novelKeys } from "../novel/api";
import { chapterKeys, createChapter, createVolume, listChapters, listVolumes, removeVolume, removeChapter, updateChapter, volumeKeys, type Chapter, type Volume } from "../novel/chapterApi";
import { createPlotOutline, listPlotOutlines, outlineKeys, removePlotOutline, updatePlotOutline, type CreatePlotOutline, type PlotOutline } from "../novel/plotOutlineApi";
import { characterKeys, characterRevisionConflict, createCharacter, getCharacter, listCharacters, removeCharacter, sortCharacters, updateCharacter, type CharacterSummary } from "../novel/characterApi";
import { CharacterOverview } from "../novel/CharacterOverview";
import { CharacterNameDialog } from "../novel/CharacterNameDialog";
import { ApiError } from "../../shared/http";
import { ConfirmDialog } from "../../shared/ui/Modal";
import { ChapterNavigator, type Removal } from "./ChapterNavigator";
import { OutlinePanel, type OutlineCategory } from "./OutlinePanel";
import { openNovelWindow } from "./novelWindows";
import { Button } from "../../shared/ui/button";
import { refreshNovelContent } from "../novel/trashApi";
import { NovelTrashDialog } from "../novel/TrashPage";

import { ChapterBody, type ChapterBodyHandle } from "./ChapterBody";
import { EditorSettings } from "./EditorSettings";
import { useEditorPreferences } from "./editorPreferences";
import { countChapterCharacters } from "./chapterFormatting";
import { sameLayout, type writeDocument } from "./chapterDocument";
import { useChapterAdoption } from "./chapterAdoption";
import { CharacterDetail } from "./CharacterDetail";
import { acceptSavedCharacter, characterChanges, characterEntry, characterPatch, type CharacterDraft, type CharacterEntry } from "./characterDraft";
import "./chapterEditor.css";
import "./characterEditor.css";

type SaveStatus = "saved" | "dirty" | "saving" | "error" | "conflict";
type EditorMode = "chapters" | "outline";
type EditorEntry = ({ kind: "chapter" } & Chapter) | ({ kind: "outline" } & PlotOutline) | CharacterEntry;
type CharacterAction = { kind: "create" | "reload" | "keep" | "discard" } | { kind: "rename" | "remove"; character: CharacterSummary };

function SidebarIcon({ collapsed }: { collapsed: boolean }) {
  return <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <rect x="3" y="4" width="18" height="16" rx="3" />
    <path d="M8 4v16" />
    <path d={collapsed ? "m12 9 3 3-3 3" : "m16 9-3 3 3 3"} />
  </svg>;
}

export function NovelEditPage({ mode = "chapters" }: { mode?: EditorMode }) {
  const { novelId = "" } = useParams();
  const userId = useAuth((state) => state.user?.userId ?? "");
  return <NovelWorkspace key={`${userId}:${novelId}:${mode}`} userId={userId} novelId={novelId} mode={mode} />;
}

function NovelWorkspace({ userId, novelId, mode }: { userId: string; novelId: string; mode: EditorMode }) {
  const client = useQueryClient();
  const key = chapterKeys.list(userId, novelId);
  const volumesKey = volumeKeys.list(userId, novelId);
  const outlinesKey = outlineKeys.list(userId, novelId);
  const charactersKey = characterKeys.list(userId, novelId);
  const novel = useQuery({ queryKey: novelKeys.detail(userId, novelId), queryFn: ({ signal }) => getNovel(novelId, signal) });
  const chapters = useQuery({ queryKey: key, queryFn: ({ signal }) => listChapters(novelId, signal), enabled: novel.isSuccess && mode === "chapters" });
  const volumes = useQuery({ queryKey: volumesKey, queryFn: ({ signal }) => listVolumes(novelId, signal), enabled: novel.isSuccess && mode === "chapters" });
  const outlines = useQuery({ queryKey: outlinesKey, queryFn: ({ signal }) => listPlotOutlines(novelId, signal), enabled: novel.isSuccess && mode === "outline" });
  const characters = useQuery({ queryKey: charactersKey, queryFn: ({ signal }) => listCharacters(novelId, signal), enabled: novel.isSuccess && mode === "outline" });
  const [outlineCategory, setOutlineCategory] = useState<OutlineCategory>("剧情大纲");
  const [charactersExpanded, setCharactersExpanded] = useState(false);
  const [characterAction, setCharacterAction] = useState<CharacterAction | null>(null);
  const [active, setActive] = useState<EditorEntry | null>(null);
  const activeRef = useRef<EditorEntry | null>(null);
  const selectedChapterId = useRef<string>(undefined);
  const selectedOutlineId = useRef<string>(undefined);
  const dirtyRef = useRef(false);
  const conflictRef = useRef(false);
  const savingRef = useRef<Promise<boolean> | null>(null);
  const [status, setStatus] = useState<SaveStatus>("saved");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const busyRef = useRef(false);
  const bodyInput = useRef<HTMLTextAreaElement>(null);
  const chapterBody = useRef<ChapterBodyHandle>(null);
  const settingsButton = useRef<HTMLButtonElement>(null);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const { preferences, update: updatePreferences, reset: resetPreferences } = useEditorPreferences(userId);
  const closeSettings = () => {
    setSettingsOpen(false);
    settingsButton.current?.focus({ preventScroll: true });
  };
  const getAdoptionChapter = useCallback(() => {
    const entry = activeRef.current;
    return !busyRef.current && entry?.kind === "chapter" ? entry : undefined;
  }, []);
  useChapterAdoption({ userId, novelId, enabled: mode === "chapters", body: chapterBody, getChapter: getAdoptionChapter });
  const [editorFocusRequest, requestEditorFocus] = useState(0);
  const [collapsed, setCollapsed] = useState(false);
  const [trashOpen, setTrashOpen] = useState(false);
  const [width, setWidth] = useState(260);
  const [windowWidth, setWindowWidth] = useState(window.innerWidth);
  useLayoutEffect(() => {
    if (editorFocusRequest) bodyInput.current?.focus();
  }, [editorFocusRequest]);
  const select = useCallback((entry: EditorEntry | null) => {
    if (entry?.kind === "chapter") selectedChapterId.current = entry.id;
    if (entry?.kind === "outline") selectedOutlineId.current = entry.id;
    activeRef.current = entry;
    setActive(entry);
    dirtyRef.current = false;
    conflictRef.current = false;
    setStatus("saved");
    setError("");
  }, []);

  useEffect(() => {
    if (dirtyRef.current || savingRef.current) return;
    const current = activeRef.current;
    if (mode === "chapters" && chapters.isSuccess) {
      const chapter = chapters.data.find((item) => item.id === (current?.id ?? selectedChapterId.current)) ?? chapters.data[0];
      if (!chapter) {
        if (current) select(null);
      } else if (current?.kind !== "chapter" || chapter.id !== current.id || chapter.revision !== current.revision) {
        select({ ...chapter, kind: "chapter" });
      }
    }
    if (current?.kind === "outline" && outlines.isSuccess) {
      const outline = outlines.data.find((item) => item.id === current.id);
      if (!outline) select(null);
      else if (outline.version !== current.version || outline.parentId !== current.parentId) select({ ...outline, kind: "outline" });
    }
    if (current?.kind === "character" && characters.isSuccess && !characters.data.some(({ id }) => id === current.id)) select(null);
  }, [mode, chapters.data, chapters.isSuccess, outlines.data, outlines.isSuccess, characters.data, characters.isSuccess, select]);
  useEffect(() => {
    const resize = () => setWindowWidth(window.innerWidth);
    window.addEventListener("resize", resize);
    return () => window.removeEventListener("resize", resize);
  }, []);
  const effectiveMax = Math.max(200, Math.min(480, windowWidth - 320));
  const actualWidth = Math.min(width, effectiveMax);

  const cacheCharacter = useCallback(async (character: CharacterSummary) => {
    const queryKey = characterKeys.list(userId, novelId);
    await client.cancelQueries({ queryKey });
    client.setQueryData<CharacterSummary[]>(queryKey, (list) => list?.map((item) => item.id === character.id ? character : item));
  }, [client, userId, novelId]);

  const persist = useCallback(async (entry: EditorEntry): Promise<EditorEntry> => {
    if (entry.kind === "chapter") {
      const saved = await updateChapter(novelId, entry);
      client.setQueryData<Chapter[]>(chapterKeys.list(userId, novelId), (list) => list?.map((item) => item.id === saved.id ? saved : item));
      void client.invalidateQueries({ queryKey: novelKeys.detail(userId, novelId) });
      void client.invalidateQueries({ queryKey: novelKeys.all(userId) });
      return { ...saved, kind: "chapter" };
    }
    if (entry.kind === "character") {
      const patch = characterPatch(entry);
      if (!Object.keys(patch).length) return entry;
      const saved = await updateCharacter(novelId, entry.id, entry.saved.revision, patch);
      await cacheCharacter(saved);
      return { ...entry, saved };
    }
    if (new TextEncoder().encode(entry.content).length > 1_000_000) {
      throw new Error("大纲正文不能超过 100 万字节");
    }
    const saved = await updatePlotOutline(novelId, entry);
    const queryKey = outlineKeys.list(userId, novelId);
    await client.cancelQueries({ queryKey });
    client.setQueryData<PlotOutline[]>(queryKey, (list) => list?.map((item) => item.id === saved.id ? saved : item));
    return { ...saved, kind: "outline" };
  }, [cacheCharacter, client, novelId, userId]);

  // 同一时间只发送一次保存请求。保存期间的新草稿使用返回的修订号继续提交。
  const save = useCallback((): Promise<boolean> => {
    if (savingRef.current) return savingRef.current;
    const run = async () => {
      while (dirtyRef.current && activeRef.current) {
        if (conflictRef.current) return false;
        const snapshot = activeRef.current;
        if (snapshot.kind !== "character" && !snapshot.title.trim()) {
          setError(snapshot.kind === "chapter" ? "章节标题不能为空" : "大纲标题不能为空");
          setStatus("error");
          return false;
        }
        setStatus("saving"); setError("");
        try {
          const saved = await persist(snapshot);
          const current = activeRef.current;
          if (!current || current.kind !== saved.kind || current.id !== saved.id) return false;
          let next = saved;
          let changed = false;
          if (current.kind === "character" && snapshot.kind === "character" && saved.kind === "character") {
            next = acceptSavedCharacter(current, snapshot, saved.saved);
            changed = Object.keys(characterChanges(next.saved, next.draft)).length > 0;
          } else if (current.kind !== "character" && snapshot.kind !== "character" && saved.kind !== "character") {
            changed = current.title !== snapshot.title || current.content !== snapshot.content ||
              (current.kind === "chapter" && snapshot.kind === "chapter" && !sameLayout(current.layout, snapshot.layout));
            if (changed) next = current.kind === "chapter" && saved.kind === "chapter"
              ? { ...saved, title: current.title, content: current.content, layout: current.layout }
              : { ...saved, title: current.title, content: current.content };
          }
          activeRef.current = next; setActive(next); dirtyRef.current = changed;
          setStatus(changed ? "dirty" : "saved");
        } catch (err) {
          if (snapshot.kind === "character" && err instanceof ApiError && err.code === characterRevisionConflict) {
            conflictRef.current = true;
            setError("人物卡已在其他位置修改，本地修改仍保留。");
            setStatus("conflict");
            return false;
          }
          setError(err instanceof Error ? err.message : "保存失败，请重试"); setStatus("error"); return false;
        }
      }
      return true;
    };
    const promise = run().finally(() => { savingRef.current = null; });
    savingRef.current = promise;
    return promise;
  }, [persist]);

  useEffect(() => {
    if (status !== "dirty") return;
    const timer = window.setTimeout(() => { void save(); }, 1000);
    return () => window.clearTimeout(timer);
  }, [active, status, save]);
  useEffect(() => {
    const beforeUnload = (event: BeforeUnloadEvent) => {
      if (!dirtyRef.current && !savingRef.current) return;
      event.preventDefault();
      event.returnValue = "";
    };
    const prepareClose = (event: Event) => {
      event.preventDefault();
      void save().then((ok) => window.dispatchEvent(new Event(
        ok ? "ai-writing:close-approved" : "ai-writing:close-declined",
      )));
    };
    window.addEventListener("ai-writing:prepare-window-close", prepareClose);
    window.addEventListener("beforeunload", beforeUnload);
    return () => {
      window.removeEventListener("ai-writing:prepare-window-close", prepareClose);
      window.removeEventListener("beforeunload", beforeUnload);
    };
  }, [save]);
  const blocker = useBlocker(({ currentLocation, nextLocation }) => currentLocation.pathname !== nextLocation.pathname && (dirtyRef.current || !!savingRef.current));
  useEffect(() => {
    if (blocker.state !== "blocked") return;
    let cancelled = false;
    void save().then((ok) => { if (!cancelled) { if (ok) blocker.proceed(); else blocker.reset(); } });
    return () => { cancelled = true; };
  }, [blocker, save]);

  function updateDraft(next: EditorEntry) {
    activeRef.current = next; dirtyRef.current = true; setActive(next);
    if (!conflictRef.current) { setStatus("dirty"); setError(""); }
  }
  function edit(field: "title" | "content", value: string) {
    const current = activeRef.current;
    if (current && current.kind !== "character" && current[field] !== value) updateDraft({ ...current, [field]: value });
  }
  function editCharacter(changes: Partial<CharacterDraft>) {
    const current = activeRef.current;
    if (!busyRef.current && current?.kind === "character") updateDraft({ ...current, draft: { ...current.draft, ...changes } });
  }
  // 只改排版也属于待保存的编辑，即使正文文本相同。
  function editChapterBody(draft: ReturnType<typeof writeDocument>) {
    const current = activeRef.current;
    if (current?.kind === "chapter" && (current.content !== draft.content || !sameLayout(current.layout, draft.layout))) {
      updateDraft({ ...current, ...draft });
    }
  }
  const withDraftLock = async (action: () => boolean | Promise<boolean>) => {
    if (busyRef.current) return false;
    busyRef.current = true;
    setBusy(true);
    try {
      return await action();
    } finally {
      busyRef.current = false;
      setBusy(false);
    }
  };
  const withSavedDraft = (action: () => void | Promise<void>) => withDraftLock(async () => {
    if (!(await save())) return false;
    await action();
    return true;
  });
  const selectEntry = (entry: EditorEntry) => {
    const current = activeRef.current;
    if (current?.kind === entry.kind && current.id === entry.id) return;
    void withSavedDraft(() => select(entry));
  };
  const reportActionError = (err: unknown) => setError(err instanceof Error ? err.message : "操作失败，请重试");
  const closeNarrowSidebar = () => { if (windowWidth <= 520) setCollapsed(true); };
  const selectCategory = (category: OutlineCategory) => {
    if (category === "剧情大纲" && outlineCategory === category) return;
    void withSavedDraft(() => {
      setOutlineCategory(category);
      if (category === "人物设定") {
        setCharactersExpanded(true);
        select(null);
        closeNarrowSidebar();
      } else {
        const outline = client.getQueryData<PlotOutline[]>(outlinesKey)?.find(({ id }) => id === selectedOutlineId.current);
        select(outline ? { ...outline, kind: "outline" } : null);
      }
    });
  };
  const selectOutline = (outline: PlotOutline) => {
    const current = activeRef.current;
    if (current?.kind === "outline" && current.id === outline.id) return;
    void withSavedDraft(() => {
      const latest = client.getQueryData<PlotOutline[]>(outlinesKey)?.find(({ id }) => id === outline.id);
      if (!latest) return;
      select({ ...latest, kind: "outline" });
      setOutlineCategory("剧情大纲");
    });
  };
  const openCharacter = (card: CharacterEntry) => {
    select(card);
    setOutlineCategory("人物设定");
    setCharactersExpanded(true);
    closeNarrowSidebar();
  };
  const selectCharacter = (id: string) => {
    if (activeRef.current?.kind === "character" && activeRef.current.id === id) { closeNarrowSidebar(); return; }
    void withSavedDraft(async () => {
      setError("");
      openCharacter(characterEntry(await getCharacter(novelId, id)));
    }).catch(reportActionError);
  };
  const showCreateCharacter = () => setCharacterAction({ kind: "create" });
  const addCharacter = async (name: string) => {
    const completed = await withSavedDraft(async () => {
      const created = await createCharacter(novelId, name);
      await client.cancelQueries({ queryKey: charactersKey });
      client.setQueryData<CharacterSummary[]>(charactersKey, (list) => [...(list ?? []).filter(({ id }) => id !== created.id), created]);
      openCharacter(characterEntry(created));
      void client.invalidateQueries({ queryKey: charactersKey });
    });
    if (!completed) throw new Error("请先解决当前编辑内容的保存问题");
  };
  const renameCharacter = async (character: CharacterSummary, name: string) => {
    const completed = await withSavedDraft(async () => {
      const { id } = character;
      const current = activeRef.current;
      const activeCharacter = current?.kind === "character" && current.id === id ? current : undefined;
      const latest = await getCharacter(novelId, id);
      if (name === latest.name || latest.name !== (activeCharacter?.saved.name ?? character.name)) {
        await cacheCharacter(latest);
        if (activeCharacter) select(characterEntry(latest, activeCharacter.draft));
        if (name !== latest.name) throw new Error("人物姓名已在其他位置修改，请重新打开重命名弹窗");
        return;
      }
      const saved = await updateCharacter(novelId, id, latest.revision, { name });
      await cacheCharacter(saved);
      if (activeCharacter) select(characterEntry(saved, activeCharacter.draft));
    });
    if (!completed) throw new Error("请先解决当前编辑内容的保存问题");
  };
  const deleteCharacter = async (id: string) => {
    const completed = await withSavedDraft(async () => {
      await removeCharacter(novelId, id);
      await client.cancelQueries({ queryKey: charactersKey });
      client.setQueryData<CharacterSummary[]>(charactersKey, (list) => list?.filter((character) => character.id !== id));
      const current = activeRef.current;
      if (current?.kind === "character" && current.id === id) select(null);
      await refreshNovelContent(client, userId, novelId);
    });
    if (!completed) throw new Error("请先解决当前编辑内容的保存问题");
  };
  const reorderCharacters = (id: string, target: string, before: boolean) => {
    void withSavedDraft(async () => {
      setError("");
      const list = client.getQueryData<CharacterSummary[]>(charactersKey) ?? [];
      const ordered = list.filter((item) => item.id !== id);
      const moved = list.find((item) => item.id === id);
      const index = ordered.findIndex((item) => item.id === target);
      if (!moved || index < 0) return;
      ordered.splice(index + (before ? 0 : 1), 0, moved);
      if (ordered.every((item, position) => item.id === list[position].id)) return;
      try {
        await sortCharacters(novelId, ordered.map((item) => item.id));
        await client.cancelQueries({ queryKey: charactersKey });
        client.setQueryData(charactersKey, ordered);
      } finally {
        void client.invalidateQueries({ queryKey: charactersKey });
      }
    }).catch(reportActionError);
  };
  const resolveCharacter = async (action: "reload" | "keep" | "discard") => {
    const completed = await withDraftLock(async () => {
      const current = activeRef.current;
      if (current?.kind !== "character") return true;
      if (action === "discard") {
        select(characters.data?.some(({ id }) => id === current.id) ? characterEntry(current.saved, current.draft) : null);
        return true;
      }
      let latest;
      try {
        latest = await getCharacter(novelId, current.id);
      } catch (err) {
        if (action !== "reload" || !(err instanceof ApiError) || err.code !== 40401) throw err;
        select(null);
        void client.invalidateQueries({ queryKey: charactersKey });
        return true;
      }
      await cacheCharacter(latest);
      const next = characterEntry(latest);
      if (action === "reload") select(next);
      else {
        const changes = characterChanges(current.saved, current.draft);
        conflictRef.current = false;
        updateDraft({ ...next, draft: { ...next.draft, ...changes } });
        await save();
      }
      return true;
    });
    if (!completed) throw new Error("请稍候再试");
  };
  const createEntry = async (creation: { kind: "chapter"; volumeId: string | null } | { kind: "volume" }, name: string) => {
    if (busyRef.current) throw new Error("请稍候再试");
    const completed = await withSavedDraft(async () => {
      if (creation.kind === "chapter") {
        const created = await createChapter(novelId, name, creation.volumeId);
        await client.cancelQueries({ queryKey: key });
        client.setQueryData<Chapter[]>(key, (list) => [...(list ?? []), created]);
        if (creation.volumeId) {
          await client.cancelQueries({ queryKey: volumesKey });
          client.setQueryData<Volume[]>(volumesKey, (list) => list?.map((item) => item.id === creation.volumeId ? { ...item, chapterCount: item.chapterCount + 1 } : item));
          void client.invalidateQueries({ queryKey: volumesKey });
        }
        select({ ...created, kind: "chapter" });
      } else {
        const created = await createVolume(novelId, name);
        await client.cancelQueries({ queryKey: volumesKey });
        client.setQueryData<Volume[]>(volumesKey, (list) => [...(list ?? []), created]);
      }
      void client.invalidateQueries({ queryKey: novelKeys.detail(userId, novelId) });
      void client.invalidateQueries({ queryKey: novelKeys.all(userId) });
    });
    if (!completed) throw new Error("请先解决当前章节的保存问题");
  };
  const createOutline = async (input: CreatePlotOutline) => {
    if (busyRef.current) throw new Error("请稍候再试");
    const completed = await withSavedDraft(async () => {
      const created = await createPlotOutline(novelId, input);
      await client.cancelQueries({ queryKey: outlinesKey });
      client.setQueryData<PlotOutline[]>(outlinesKey, (list) => [...(list ?? []).filter((item) => item.id !== created.id), created]);
      select({ ...created, kind: "outline" });
      setOutlineCategory("剧情大纲");
      void client.invalidateQueries({ queryKey: outlinesKey });
    });
    if (!completed) throw new Error("请先解决当前大纲的保存问题");
  };
  const removeEntry = async (removal: Removal) => {
    if (busyRef.current) throw new Error("请稍候再试");
    const completed = await withSavedDraft(async () => {
      setError("");
      if (removal.kind === "volume") await removeVolume(novelId, removal.volume.id);
      else await removeChapter(novelId, removal.chapter.id);
      await Promise.all([client.cancelQueries({ queryKey: key }), client.cancelQueries({ queryKey: volumesKey })]);
      const removed = (chapter: Chapter) => removal.kind === "chapter" ? chapter.id === removal.chapter.id : chapter.volumeId === removal.volume.id;
      const remaining = (client.getQueryData<Chapter[]>(key) ?? []).filter((chapter) => !removed(chapter));
      client.setQueryData<Chapter[]>(key, remaining);
      if (removal.kind === "volume") client.setQueryData<Volume[]>(volumesKey, (list) => list?.filter((item) => item.id !== removal.volume.id));
      const current = activeRef.current;
      if (current?.kind === "chapter" && removed(current)) {
        select(remaining.length ? { ...remaining[0], kind: "chapter" } : null);
      }
      await refreshNovelContent(client, userId, novelId);
    }).catch((err: unknown) => {
      setError(err instanceof Error ? err.message : "删除失败，请重试");
      throw err;
    });
    if (!completed) throw new Error("请先解决当前章节的保存问题");
  };
  const removeOutline = async (outline: PlotOutline) => {
    const completed = await withSavedDraft(async () => {
      await removePlotOutline(novelId, outline.id);
      await client.cancelQueries({ queryKey: outlinesKey });
      const removed = (item: PlotOutline) => item.id === outline.id || item.parentId === outline.id;
      client.setQueryData<PlotOutline[]>(outlinesKey, (list) => list?.filter((item) => !removed(item)));
      const current = activeRef.current;
      if (current?.kind === "outline" && removed(current)) select(null);
      await refreshNovelContent(client, userId, novelId);
    });
    if (!completed) throw new Error("请先解决当前大纲的保存问题");
  };
  const resizeStart = (event: React.PointerEvent<HTMLDivElement>) => {
    event.preventDefault();
    const startX = event.clientX, startWidth = actualWidth;
    event.currentTarget.setPointerCapture(event.pointerId);
    const node = event.currentTarget;
    const move = (e: PointerEvent) => setWidth(Math.max(200, Math.min(effectiveMax, startWidth + e.clientX - startX)));
    const end = () => { node.removeEventListener("pointermove", move); node.removeEventListener("pointerup", end); node.removeEventListener("pointercancel", end); };
    node.addEventListener("pointermove", move); node.addEventListener("pointerup", end); node.addEventListener("pointercancel", end);
  };

  const showingCharacters = mode === "outline" && outlineCategory === "人物设定";
  const character = active?.kind === "character" ? active : null;
  const textEntry = active?.kind !== "character" ? active : null;
  const textForCount = useDeferredValue(textEntry?.content ?? "");
  const ignorePunctuation = mode === "chapters" && preferences.ignorePunctuation;
  const ignoreWhitespace = mode !== "chapters" || preferences.ignoreWhitespace;
  const wordCount = useMemo(() => countChapterCharacters(textForCount, ignorePunctuation, ignoreWhitespace),
    [textForCount, ignorePunctuation, ignoreWhitespace]);
  const writingStyle = {
    "--editor-width": preferences.width + "px",
    "--editor-font-size": preferences.fontSize + "px",
    "--editor-line-height": preferences.lineHeight,
    "--editor-paragraph-gap": preferences.paragraphGap + "px",
    "--editor-indent": preferences.indent + "em",
  } as CSSProperties;
  const emptyEditorHint = mode === "chapters"
    ? chapters.isPending || volumes.isPending ? "正在加载章节…" : "在左侧右键新建章节，开始写作"
    : outlines.isPending ? "正在加载大纲…" : outlines.isError ? "加载大纲失败，请在左侧重试" : outlines.data?.length ? "在左侧选择大纲，或右键新增剧情大纲" : "在左侧右键新增剧情大纲";

  if (novel.isPending) return <div className="workspace-state" role="status">正在加载小说…</div>;
  if (novel.isError) return <div className="workspace-state"><p className="error" role="alert">{novel.error.message}</p><Button onClick={() => void novel.refetch()}>重试</Button>{mode === "chapters" && <Link to="/bookshelf">返回书架</Link>}</div>;
  const writingFooter = <footer className="writing-footer">
    <span className="writing-footer-title" title={novel.data.name}>{novel.data.name}</span>
    <span>字数：{wordCount}</span>
  </footer>;
  const saveStatus = <div className="save-status" role="status">{status === "saving" ? "正在保存…" : status === "dirty" ? "等待保存" : status === "error" ? "保存失败" : status === "conflict" ? "版本冲突" : active ? "已保存" : ""}</div>;
  const errorNotice = error && <div className="workspace-error" role="alert">
    {error}{" "}{status === "error" && <button disabled={busy} onClick={() => void save()}>重试保存</button>}
    {character && status === "error" && <button disabled={busy} onClick={() => setCharacterAction({ kind: "discard" })}>放弃本地修改</button>}
    {status === "conflict" && <>
      <button disabled={busy} onClick={() => setCharacterAction({ kind: "reload" })}>加载最新版本</button>
      <button disabled={busy} onClick={() => setCharacterAction({ kind: "keep" })}>保留本地修改并保存</button>
    </>}
  </div>;
  const closeCharacterAction = () => setCharacterAction(null);
  const resolutionAction = characterAction?.kind === "reload" || characterAction?.kind === "keep" || characterAction?.kind === "discard"
    ? characterAction.kind : null;
  const resolution = characterAction?.kind === "reload"
    ? { title: "加载最新版本", description: "当前未保存的修改将被放弃，并从服务器加载最新人物资料。", confirmLabel: "确认加载" }
    : characterAction?.kind === "keep"
      ? { title: "保留本地修改", description: "你修改过的字段将使用本地内容，其余字段将保留服务器最新内容。扩展设定会作为一个整体保存。", confirmLabel: "确认保存" }
      : { title: "放弃本地修改", description: "当前未保存的修改将被放弃。", confirmLabel: "确认放弃" };
  return <div className={mode === "chapters" ? "workspace chapter-workspace" : "workspace"}>
    {!collapsed && <aside className="workspace-sidebar" style={{ width: actualWidth }} aria-label="小说导航">
      <div className="workspace-novel-heading">{mode === "chapters" ? <Link to="/bookshelf">← 返回书架</Link> : <strong title={novel.data.name}>{novel.data.name}</strong>}</div>
      <div className="workspace-panel chapter-panel" id={mode === "outline" ? "outline-panel" : "chapter-panel"}>
        {mode === "outline" ? <OutlinePanel query={outlines} active={active?.kind === "outline" ? active : null} busy={busy}
          selectedCategory={outlineCategory} onSelectCategory={selectCategory}
          characters={{ query: characters, activeId: character?.id, expanded: charactersExpanded,
            onToggle: () => setCharactersExpanded(!charactersExpanded), onSelect: selectCharacter, onCreate: showCreateCharacter,
            onRename: (character) => setCharacterAction({ kind: "rename", character }),
            onRemove: (character) => setCharacterAction({ kind: "remove", character }), onSort: reorderCharacters }}
          onSelect={selectOutline} onCreate={createOutline} onRemove={removeOutline} onFocusEditor={() => requestEditorFocus((request) => request + 1)} /> :
          chapters.isPending || volumes.isPending ? <p role="status">正在加载章节…</p> : chapters.isError || volumes.isError ? <><p className="error" role="alert">{chapters.error?.message || volumes.error?.message}</p><Button variant="outline" onClick={() => { if (chapters.isError) void chapters.refetch(); if (volumes.isError) void volumes.refetch(); }}>重试</Button></> : <ChapterNavigator chapters={chapters.data} volumes={volumes.data} active={active?.kind === "chapter" ? active : null} busy={busy} onSelect={(chapter) => selectEntry({ ...chapter, kind: "chapter" })} onCreate={createEntry} onRemove={removeEntry} />}
      </div>
      <button className="workspace-collapse" onClick={() => setCollapsed(true)} aria-label="收起侧边栏" title="收起侧边栏"><SidebarIcon collapsed={false} /></button>
      <div className="workspace-resizer" role="separator" tabIndex={0} aria-label="调整侧边栏宽度" aria-orientation="vertical" aria-valuemin={200} aria-valuemax={effectiveMax} aria-valuenow={actualWidth} onPointerDown={resizeStart} onKeyDown={(e) => { if (e.key === "ArrowLeft" || e.key === "ArrowRight") { e.preventDefault(); setWidth(Math.max(200, Math.min(effectiveMax, actualWidth + (e.key === "ArrowRight" ? 10 : -10)))); } }} />
    </aside>}
    {collapsed && <aside className="workspace-collapsed-sidebar" aria-label="小说导航">
      {mode === "chapters" && <Link className="workspace-collapsed-back" to="/bookshelf" aria-label="返回书架" title="返回书架">←</Link>}
      <button className="workspace-expand" onClick={() => setCollapsed(false)} aria-label="展开侧边栏" title="展开侧边栏"><SidebarIcon collapsed /></button>
    </aside>}
    <main className="workspace-main">
      <header className="workspace-header">{mode === "chapters" ? <>
        <button type="button" className="workspace-settings" onClick={() => openNovelWindow(novelId, "outline")}>
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M6 3h8l4 4v14H6zM14 3v5h4M9 12h6M9 16h6" />
          </svg><span>大纲</span>
        </button>
        <button type="button" className="workspace-settings" onClick={() => openNovelWindow(novelId, "chat")}><svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M21 11.5a8.5 8.5 0 0 1-8.5 8.5H4l-3 2V11.5A8.5 8.5 0 0 1 9.5 3h3a8.5 8.5 0 0 1 8.5 8.5Z" /><path d="M7 10h8M7 14h5" /></svg><span>AI 对话</span></button>
        <button type="button" className="workspace-settings" aria-label="回收站" title="回收站" onClick={() => setTrashOpen(true)}>
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M3 6h18M8 6V3h8v3M5 6l1 14h12l1-14M10 10v6m4-6v6" />
          </svg><span>回收站</span>
        </button>
        <button type="button" className="workspace-settings" disabled={busy || active?.kind !== "chapter"}
          onMouseDown={(event) => event.preventDefault()} onClick={() => chapterBody.current?.format()}>
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M4 5h16M8 9h12M4 13h16M4 17h16M4 21h16" />
          </svg><span>一键排版</span>
        </button>
        <button ref={settingsButton} type="button" className="workspace-settings" aria-label="更多设置"
          aria-expanded={settingsOpen} aria-controls="editor-settings-panel" onClick={() => setSettingsOpen(!settingsOpen)}><svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M9.7 4.3 10.1 2.8h3.8l.4 1.5a8 8 0 0 1 1.7.7l1.4-.8 2.7 2.7-.8 1.4c.3.5.5 1.1.7 1.7l1.5.4v3.8l-1.5.4a8 8 0 0 1-.7 1.7l.8 1.4-2.7 2.7-1.4-.8a8 8 0 0 1-1.7.7l-.4 1.5h-3.8l-.4-1.5a8 8 0 0 1-1.7-.7l-1.4.8-2.7-2.7.8-1.4a8 8 0 0 1-.7-1.7l-1.5-.4v-3.8l1.5-.4a8 8 0 0 1 .7-1.7l-.8-1.4 2.7-2.7 1.4.8a8 8 0 0 1 1.7-.7Z" /><circle cx="12" cy="12" r="2.5" /></svg><span>更多设置</span></button></> : <strong className="outline-window-title">{outlineCategory}</strong>}{!character && saveStatus}</header>
      {!character && errorNotice}
      {mode === "chapters" ? <div className="chapter-editor-grid" data-settings-open={settingsOpen}
        onKeyDown={(event) => {
          if (event.key === "Escape" && !event.defaultPrevented && !event.nativeEvent.isComposing && settingsOpen) setSettingsOpen(false);
        }}>
        <div className="chapter-editor-main">
          {active?.kind === "chapter" ? <>
            <div className="writing-area chapter-writing-area" style={writingStyle}>
              <input aria-label="章节标题" maxLength={50} value={active.title} readOnly={busy}
                onChange={(event) => edit("title", event.currentTarget.value)} placeholder="章节标题" />
              <ChapterBody key={active.id} bodyRef={chapterBody} content={active.content} layout={active.layout}
                readOnly={busy} preferences={preferences} onEdit={editChapterBody} />
            </div>
            {writingFooter}
          </> : <div className="workspace-empty"><p>{emptyEditorHint}</p></div>}
        </div>
        <EditorSettings open={settingsOpen} onClose={closeSettings} preferences={preferences}
          onChange={updatePreferences} onReset={resetPreferences} />
      </div> : showingCharacters ? character ? <CharacterDetail key={character.id} draft={character.draft} readOnly={busy}
        status={saveStatus} error={errorNotice} onEdit={editCharacter} onBack={() => selectCategory("人物设定")} /> :
        <CharacterOverview query={characters} busy={busy} onCreate={showCreateCharacter} onSelect={selectCharacter} /> :
        textEntry ? <>
          <div className="writing-area">
            <input aria-label="大纲标题" maxLength={50} value={textEntry.title} readOnly={busy}
              onChange={(event) => edit("title", event.currentTarget.value)} placeholder="大纲标题" />
            <textarea ref={bodyInput} aria-label="大纲正文" value={textEntry.content} readOnly={busy}
              onChange={(event) => edit("content", event.currentTarget.value)} placeholder="开始写下你的大纲…" spellCheck={false} />
          </div>
          {writingFooter}
        </> : <div className="workspace-empty"><p>{emptyEditorHint}</p></div>}
    </main>
    {characterAction?.kind === "create" && <CharacterNameDialog onClose={closeCharacterAction} onSubmit={addCharacter} />}
    {characterAction?.kind === "rename" && <CharacterNameDialog initialName={characterAction.character.name} onClose={closeCharacterAction}
      onSubmit={(name) => renameCharacter(characterAction.character, name)} />}
    {characterAction?.kind === "remove" && <ConfirmDialog title="删除人物" description={`确定删除“${characterAction.character.name}”？人物将移至本小说的回收站。`}
      onCancel={closeCharacterAction} onConfirm={() => deleteCharacter(characterAction.character.id)} />}
    {resolutionAction && <ConfirmDialog {...resolution} onCancel={closeCharacterAction} onConfirm={() => resolveCharacter(resolutionAction)} />}
    {trashOpen && <NovelTrashDialog novelId={novelId} onClose={() => setTrashOpen(false)} />}
  </div>;
}
