import { useRef, useState, type DragEvent, type FormEvent, type KeyboardEvent, type MouseEvent } from "react";
import type { UseQueryResult } from "@tanstack/react-query";
import { Button } from "../../shared/ui/button";
import { ContextMenu, type MenuPosition } from "../../shared/ui/ContextMenu";
import { ConfirmDialog, Modal } from "../../shared/ui/Modal";
import { plotOutlineTypes, type CreatePlotOutline, type PlotOutline, type PlotOutlineType } from "../novel/plotOutlineApi";
import type { CharacterSummary } from "../novel/characterApi";

const labels = { NOVEL: "作品大纲", VOLUME: "分卷大纲", CHAPTER: "章节大纲" } as const;
export type OutlineCategory = "剧情大纲" | "人物设定";
const noOutlines: PlotOutline[] = [];

type MenuTarget = { outline: PlotOutline } | { character?: CharacterSummary };

interface CharacterNavigation {
  query: UseQueryResult<CharacterSummary[]>;
  activeId?: string;
  expanded: boolean;
  onToggle: () => void;
  onSelect: (id: string) => void;
  onCreate: () => void;
  onRename: (character: CharacterSummary) => void;
  onRemove: (character: CharacterSummary) => void;
  onSort: (id: string, target: string, before: boolean) => void;
}

function CreateOutlineDialog({ initialType, outlines, onClose, onCreate }: {
  initialType: PlotOutlineType;
  outlines: PlotOutline[];
  onClose: (created?: boolean) => void;
  onCreate: (outline: CreatePlotOutline) => Promise<void>;
}) {
  const [type, setType] = useState(initialType);
  const [parentId, setParentId] = useState("");
  const [title, setTitle] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const pending = useRef(false);
  const parents = outlines.filter((outline) => outline.type === "VOLUME");

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (pending.current) return;
    const dialog = event.currentTarget.closest("dialog");
    const name = title.trim();
    if (!name) { setError("请输入大纲标题"); return; }
    pending.current = true;
    setBusy(true);
    setError("");
    try {
      await onCreate({ type, title: name, parentId: type === "CHAPTER" && parentId ? parentId : null });
      // 先退出原生模态状态，再把焦点移到主编辑区。
      dialog?.close();
      onClose(true);
    } catch (err) {
      setError(err instanceof Error ? err.message : "创建失败，请重试");
    } finally {
      pending.current = false;
      setBusy(false);
    }
  };

  return <Modal title="新增剧情大纲" busy={busy} onCancel={onClose}>
    <form className="outline-create-form" onSubmit={submit}>
      <label>大纲层级
        <select value={type} disabled={busy} onChange={(event) => {
          const next = event.target.value as PlotOutlineType;
          setType(next);
          setParentId("");
        }}>
          {plotOutlineTypes.map((level) => <option key={level} value={level}>{labels[level]}</option>)}
        </select>
      </label>
      {type === "CHAPTER" && <label>上级大纲
        <select value={parentId} disabled={busy} onChange={(event) => setParentId(event.target.value)}>
          <option value="">无</option>
          {parents.map((outline) => <option key={outline.id} value={outline.id}>{outline.title}</option>)}
        </select>
      </label>}
      <label>大纲标题
        <input autoFocus maxLength={50} value={title} disabled={busy} onChange={(event) => setTitle(event.target.value)} />
      </label>
      {error && <p className="error" role="alert">{error}</p>}
      <div className="chapter-create-actions">
        <Button type="button" variant="outline" disabled={busy} onClick={() => onClose()}>取消</Button>
        <Button type="submit" disabled={busy}>{busy ? "正在新增…" : "确认新增"}</Button>
      </div>
    </form>
  </Modal>;
}

export function OutlinePanel({ query, active, busy, selectedCategory, characters, onSelectCategory, onSelect, onCreate, onRemove, onFocusEditor }: {
  query: UseQueryResult<PlotOutline[]>;
  active: PlotOutline | null;
  busy: boolean;
  selectedCategory: OutlineCategory;
  characters: CharacterNavigation;
  onSelectCategory: (category: OutlineCategory) => void;
  onSelect: (outline: PlotOutline) => void;
  onCreate: (outline: CreatePlotOutline) => Promise<void>;
  onRemove: (outline: PlotOutline) => Promise<void>;
  onFocusEditor: () => void;
}) {
  const outlines = query.data ?? noOutlines;
  const [plotCollapsed, setPlotCollapsed] = useState(false);
  const [menu, setMenu] = useState<(MenuPosition & { target?: MenuTarget }) | null>(null);
  const [removal, setRemoval] = useState<PlotOutline | null>(null);
  const [creation, setCreation] = useState<{ type: PlotOutlineType; opener: HTMLElement | null } | null>(null);
  const draggedId = useRef<string | null>(null);
  const [drop, setDrop] = useState<{ id: string; before: boolean } | null>(null);
  const plotSelected = selectedCategory === "剧情大纲";
  const characterTarget = menu?.target && "character" in menu.target ? menu.target : undefined;
  const menuCharacter = characterTarget?.character;
  const menuOutline = menu?.target && "outline" in menu.target ? menu.target.outline : undefined;

  const openMenu = (event: KeyboardEvent<HTMLElement> | MouseEvent<HTMLElement>, target?: MenuTarget) => {
    if ("key" in event && event.key !== "ContextMenu" && !(event.shiftKey && event.key === "F10")) return;
    event.preventDefault();
    event.stopPropagation();
    if (busy || creation || removal) return;
    const element = event.target instanceof HTMLElement ? event.target : event.currentTarget;
    const opener = element.closest("button") ?? event.currentTarget;
    const rect = opener.getBoundingClientRect();
    setMenu("key" in event
      ? { x: rect.left + 8, y: rect.bottom, opener, target }
      : { x: event.clientX, y: event.clientY, opener, target });
  };
  const closeMenu = (restoreFocus: boolean) => {
    if (restoreFocus) menu?.opener?.focus();
    setMenu(null);
  };
  const closeCreation = (created = false) => {
    const opener = creation?.opener;
    setCreation(null);
    if (created) {
      setPlotCollapsed(false);
      onFocusEditor();
    } else {
      requestAnimationFrame(() => opener?.focus());
    }
  };

  function beforeRow(event: DragEvent<HTMLButtonElement>) {
    const rect = event.currentTarget.getBoundingClientRect();
    return event.clientY < rect.top + rect.height / 2;
  }

  function endDrag() {
    draggedId.current = null;
    setDrop(null);
  }

  return <div className="outline-navigator" role="group" tabIndex={0} aria-label="大纲目录，右键打开菜单"
    onContextMenu={(event) => openMenu(event)} onKeyDown={(event) => openMenu(event)}>
    {query.isPending && <p role="status">正在加载大纲…</p>}
    {query.isError && <>
      <p role="alert" className="error">{query.error.message}</p>
      <Button variant="outline" onClick={() => void query.refetch()}>重试</Button>
    </>}
    <div className="chapter-list">
      <div>
        <button type="button" className="volume-item" aria-expanded={!plotCollapsed} aria-pressed={plotSelected} disabled={busy} onClick={() => {
          setPlotCollapsed(plotSelected && !plotCollapsed);
          onSelectCategory("剧情大纲");
        }}>
          <span aria-hidden="true" className="volume-chevron">{plotCollapsed ? "▸" : "▾"}</span>
          <span className="volume-name">剧情大纲</span>
        </button>
        {!plotCollapsed && <div className="volume-chapters outline-groups">
          {plotOutlineTypes.map((type) => {
            const label = labels[type];
            const entries = outlines.filter((outline) => outline.type === type);
            return <section key={type} aria-label={label}>
              <h3 className="outline-group-label">{label}</h3>
              {entries.length > 0 ? <div className="volume-chapters outline-entries">
                {entries.map((outline) => <button key={outline.id} type="button" disabled={busy}
                  className={plotSelected && active?.id === outline.id ? "chapter-item active" : "chapter-item"}
                  aria-current={plotSelected && active?.id === outline.id ? "true" : undefined}
                  onContextMenu={(event) => openMenu(event, { outline })} onKeyDown={(event) => openMenu(event, { outline })}
                  onClick={() => onSelect(outline)}>
                  {active?.id === outline.id ? active.title || "未命名大纲" : outline.title}
                </button>)}
              </div> : query.data && <p className="workspace-hint">无</p>}
            </section>;
          })}
        </div>}
      </div>
      <div>
        <div className="character-tree-heading" onContextMenu={(event) => openMenu(event, { character: undefined })}
          onKeyDown={(event) => openMenu(event, { character: undefined })}>
          <button type="button" className="character-tree-toggle volume-chevron" aria-expanded={characters.expanded}
            aria-controls="character-tree-items" aria-label={characters.expanded ? "折叠人物列表" : "展开人物列表"}
            disabled={busy} onClick={characters.onToggle}>{characters.expanded ? "▾" : "▸"}</button>
          <button type="button" className="volume-item character-tree-parent" aria-pressed={!plotSelected && !characters.activeId}
            disabled={busy} onClick={() => onSelectCategory("人物设定")}>
            <span className="volume-name">人物设定</span>
          </button>
          <button type="button" className="character-tree-add" aria-label="新建人物" title="新建人物" disabled={busy}
            onClick={characters.onCreate}>+</button>
        </div>
        <div id="character-tree-items" className="volume-chapters character-tree-items" hidden={!characters.expanded}>
          {characters.expanded && characters.query.isError && !characters.query.data && <>
            <p className="workspace-hint">人物列表加载失败</p>
            <Button variant="outline" onClick={() => void characters.query.refetch()}>重试加载人物</Button>
          </>}
          {characters.expanded && (characters.query.isPending ? <p className="workspace-hint" role="status">正在加载人物…</p> :
            characters.query.data?.map((character) => <button key={character.id} type="button" disabled={busy}
              className={characters.activeId === character.id ? "chapter-item active" : "chapter-item"}
              title={character.name} aria-current={characters.activeId === character.id ? "true" : undefined}
              draggable={!busy} data-drop={drop?.id === character.id ? drop.before ? "before" : "after" : undefined}
              onContextMenu={(event) => openMenu(event, { character })} onKeyDown={(event) => openMenu(event, { character })}
              onClick={() => characters.onSelect(character.id)}
              onDragStart={(event) => {
                draggedId.current = character.id;
                event.dataTransfer.effectAllowed = "move";
                event.dataTransfer.setData("text/plain", character.id);
              }}
              onDragOver={(event) => {
                if (busy || !draggedId.current || draggedId.current === character.id) return;
                event.preventDefault();
                event.dataTransfer.dropEffect = "move";
                const before = beforeRow(event);
                setDrop((previous) => previous?.id === character.id && previous.before === before ? previous : { id: character.id, before });
              }}
              onDragLeave={() => setDrop((previous) => previous?.id === character.id ? null : previous)}
              onDragEnd={endDrag}
              onDrop={(event) => {
                const id = draggedId.current;
                if (busy || !id || id === character.id) return;
                event.preventDefault();
                endDrag();
                characters.onSort(id, character.id, beforeRow(event));
              }}>
              {character.name}
            </button>))}
        </div>
      </div>
    </div>
    {menu && <ContextMenu position={menu} label={characterTarget ? `${characterTarget.character?.name ?? "人物设定"}操作` : menuOutline ? `${menuOutline.title}操作` : "大纲目录操作"}
      onClose={closeMenu} items={[
      ...(menuOutline ? [{ label: "删除大纲", action: () => { setRemoval(menuOutline); setMenu(null); } }] : []),
      ...(!characterTarget && query.data ? [{ label: "新增剧情大纲", children: plotOutlineTypes.map((type) => ({ label: labels[type], action: () => {
        setCreation({ type, opener: menu.opener });
        setMenu(null);
      } })) }] : []),
      { label: "新建人物", action: () => { characters.onCreate(); setMenu(null); } },
      ...(menuCharacter ? [
        { label: "重命名人物", action: () => { characters.onRename(menuCharacter); setMenu(null); } },
        { label: "删除人物", action: () => { characters.onRemove(menuCharacter); setMenu(null); } },
      ] : []),
    ]} />}
    {removal && <ConfirmDialog title="删除大纲"
      description={`确定删除“${removal.title}”？${outlines.some((outline) => outline.parentId === removal.id) ? "大纲及其子大纲将一起移至本小说的回收站。" : "大纲将移至本小说的回收站。"}`}
      onCancel={() => setRemoval(null)} onConfirm={() => onRemove(removal)} />}
    {creation && <CreateOutlineDialog initialType={creation.type} outlines={outlines} onClose={closeCreation} onCreate={onCreate} />}
  </div>;
}
