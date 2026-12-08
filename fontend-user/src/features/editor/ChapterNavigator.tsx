import { useEffect, useRef, useState, type KeyboardEvent, type MouseEvent } from "react";
import { createPortal } from "react-dom";
import type { Chapter, Volume } from "../novel/chapterApi";
import { Button } from "../../shared/ui/button";
import { ContextMenu, type MenuPosition } from "../../shared/ui/ContextMenu";
import { ConfirmDialog } from "../../shared/ui/Modal";

type Creation = { kind: "chapter"; volumeId: string | null } | { kind: "volume" };
export type Removal = { kind: "chapter"; chapter: Chapter } | { kind: "volume"; volume: Volume };
type Menu = MenuPosition & { volume: Volume | null; chapter: Chapter | null };

function CreateDialog({ creation, busy, onCancel, onConfirm }: {
  creation: Creation; busy: boolean; onCancel: () => void; onConfirm: (name: string) => Promise<void>;
}) {
  const element = useRef<HTMLDialogElement>(null);
  const submitted = useRef(false);
  const [name, setName] = useState("");
  const [error, setError] = useState("");
  const label = creation.kind === "volume" ? "卷" : "章节";
  useEffect(() => {
    const node = element.current!;
    node.showModal();
    return () => node.close();
  }, []);
  const submit = async () => {
    if (submitted.current || busy) return;
    const trimmed = name.trim();
    if (!trimmed) { setError(`请输入${label}名称`); return; }
    submitted.current = true; setError("");
    try { await onConfirm(trimmed); }
    catch (err) { setError(err instanceof Error ? err.message : "创建失败，请重试"); }
    finally { submitted.current = false; }
  };
  return createPortal(<dialog ref={element} className="chapter-create-dialog" aria-labelledby="chapter-create-title"
    onCancel={(event) => { event.preventDefault(); if (!busy) onCancel(); }}
    onClick={(event) => {
      if (busy || event.target !== event.currentTarget) return;
      const bounds = event.currentTarget.getBoundingClientRect();
      if (event.clientX < bounds.left || event.clientX > bounds.right || event.clientY < bounds.top || event.clientY > bounds.bottom) onCancel();
    }}>
    <form onSubmit={(event) => { event.preventDefault(); void submit(); }}>
      <h2 id="chapter-create-title">新建{label}</h2>
      <label htmlFor="chapter-create-name">{label}名称</label>
      <input id="chapter-create-name" autoFocus maxLength={creation.kind === "volume" ? 25 : 50} value={name} disabled={busy}
        onChange={(event) => { setName(event.target.value); setError(""); }} placeholder={`请输入${label}名称`} />
      {error && <p className="error" role="alert">{error}</p>}
      <div className="chapter-create-actions"><Button type="button" variant="outline" disabled={busy} onClick={onCancel}>取消</Button><Button type="submit" disabled={busy}>{busy ? "正在创建…" : "确认新建"}</Button></div>
    </form>
  </dialog>, document.body);
}

export function ChapterNavigator({ chapters, volumes, active, busy, onSelect, onCreate, onRemove }: {
  chapters: Chapter[]; volumes: Volume[]; active: Chapter | null; busy: boolean;
  onSelect: (chapter: Chapter) => void; onCreate: (creation: Creation, name: string) => Promise<void>; onRemove: (removal: Removal) => Promise<void>;
}) {
  const [menu, setMenu] = useState<Menu | null>(null);
  const [removal, setRemoval] = useState<Removal | null>(null);
  const [creation, setCreation] = useState<Creation | null>(null);
  const [collapsed, setCollapsed] = useState<Set<string>>(() => new Set());
  const openMenu = (event: MouseEvent<HTMLElement>, volume: Volume | null, chapter: Chapter | null = null) => {
    event.preventDefault(); event.stopPropagation();
    if (busy || creation || removal) return;
    setMenu({ x: event.clientX, y: event.clientY, volume, chapter, opener: event.currentTarget });
  };
  const openKeyboardMenu = (event: KeyboardEvent<HTMLElement>, volume: Volume | null, chapter: Chapter | null = null) => {
    if (event.key !== "ContextMenu" && !(event.shiftKey && event.key === "F10")) return;
    event.preventDefault(); event.stopPropagation();
    if (busy || creation || removal) return;
    const rect = event.currentTarget.getBoundingClientRect();
    setMenu({ x: rect.left + 8, y: rect.bottom, volume, chapter, opener: event.currentTarget });
  };
  const closeMenu = (restore: boolean) => { if (restore) menu?.opener?.focus(); setMenu(null); };
  const chapterButton = (chapter: Chapter) => <button key={chapter.id} disabled={busy} className={active?.id === chapter.id ? "chapter-item active" : "chapter-item"}
    onContextMenu={(event) => openMenu(event, null, chapter)} onKeyDown={(event) => openKeyboardMenu(event, null, chapter)}
    onClick={() => onSelect(chapter)}>{active?.id === chapter.id ? active.title || "未命名章节" : chapter.title}</button>;
  return <div className="chapter-navigator" role="group" tabIndex={0} aria-label="章节目录，右键打开菜单" onContextMenu={(event) => openMenu(event, null)} onKeyDown={(event) => openKeyboardMenu(event, null)}>
    {chapters.length === 0 && volumes.length === 0 && <p className="workspace-hint">在此处右键，新建章节或卷。</p>}
    <div className="chapter-list">
      {chapters.filter((chapter) => chapter.volumeId === null).map(chapterButton)}
      {volumes.map((volume) => <div className="volume-group" key={volume.id}>
        <button type="button" className="volume-item" aria-expanded={!collapsed.has(volume.id)} disabled={busy}
          onContextMenu={(event) => openMenu(event, volume)} onKeyDown={(event) => openKeyboardMenu(event, volume)}
          onClick={() => setCollapsed((previous) => { const next = new Set(previous); if (next.has(volume.id)) next.delete(volume.id); else next.add(volume.id); return next; })}>
          <span aria-hidden="true" className="volume-chevron">{collapsed.has(volume.id) ? "▸" : "▾"}</span><span className="volume-name">{volume.name}</span><span className="volume-count">{volume.chapterCount}</span>
        </button>
        {!collapsed.has(volume.id) && <div className="volume-chapters">{chapters.filter((chapter) => chapter.volumeId === volume.id).map(chapterButton)}</div>}
      </div>)}
    </div>
    {menu && <ContextMenu position={menu} label={menu.chapter ? `${menu.chapter.title}操作` : menu.volume ? `${menu.volume.name}操作` : "章节目录操作"} onClose={closeMenu} items={[
      ...(menu.chapter ? [{ label: "删除章节", action: () => { setRemoval({ kind: "chapter", chapter: menu.chapter! }); setMenu(null); } }] : []),
      ...(menu.volume ? [
        { label: "删除卷", action: () => { setRemoval({ kind: "volume", volume: menu.volume! }); setMenu(null); } },
        { label: "添加章节", action: () => { setCreation({ kind: "chapter", volumeId: menu.volume!.id }); setMenu(null); } },
      ] : [
        { label: "新建章节", action: () => { setCreation({ kind: "chapter", volumeId: null }); setMenu(null); } },
        { label: "新建卷", action: () => { setCreation({ kind: "volume" }); setMenu(null); } },
      ]),
    ]} />}
    {removal && <ConfirmDialog title={removal.kind === "chapter" ? "删除章节" : "删除卷"}
      description={removal.kind === "chapter" ? `确定删除“${removal.chapter.title}”？章节将移至本小说的回收站。` : removal.volume.chapterCount ? `确定删除“${removal.volume.name}”？卷及其中章节将一起移至本小说的回收站。` : `确定删除空卷“${removal.volume.name}”？空卷将移至本小说的回收站。`}
      onCancel={() => setRemoval(null)} onConfirm={() => onRemove(removal)} />}
    {creation && <CreateDialog creation={creation} busy={busy} onCancel={() => setCreation(null)} onConfirm={async (name) => { await onCreate(creation, name); if (creation.kind === "chapter" && creation.volumeId) setCollapsed((previous) => { const next = new Set(previous); next.delete(creation.volumeId!); return next; }); setCreation(null); }} />}
  </div>;
}
