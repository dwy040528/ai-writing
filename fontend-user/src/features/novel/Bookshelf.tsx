import { useState, type KeyboardEvent, type MouseEvent } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Link, useNavigate } from "react-router-dom";
import { useAuth } from "../auth";
import { listNovels, novelKeys, removeNovel, type Novel } from "./api";
import { NovelCover } from "./NovelCover";
import { refreshNovelContent } from "./trashApi";
import { Button } from "../../shared/ui/button";
import { ContextMenu, type MenuPosition } from "../../shared/ui/ContextMenu";
import { ConfirmDialog } from "../../shared/ui/Modal";

export function Bookshelf() {
  const userId = useAuth((state) => state.user?.userId ?? "");
  const query = useQuery({ queryKey: novelKeys.all(userId), queryFn: ({ signal }) => listNovels(signal) });
  const client = useQueryClient();
  const navigate = useNavigate();
  const [menu, setMenu] = useState<(MenuPosition & { novel: Novel }) | null>(null);
  const [removal, setRemoval] = useState<Novel | null>(null);
  const openMenu = (event: MouseEvent<HTMLElement> | KeyboardEvent<HTMLElement>, novel: Novel) => {
    if ("key" in event && event.key !== "ContextMenu" && !(event.shiftKey && event.key === "F10")) return;
    event.preventDefault(); event.stopPropagation();
    if (removal) return;
    const rect = event.currentTarget.getBoundingClientRect();
    setMenu({ novel, opener: event.currentTarget, x: "clientX" in event ? event.clientX : rect.left + 8, y: "clientY" in event ? event.clientY : rect.bottom });
  };
  return <>
    <div className="shelf-toolbar" role="toolbar" aria-label="书架工具栏"><h1>书架</h1><Button asChild><Link to="/novels/new">新增小说</Link></Button></div>
    {query.isPending ? <p role="status">正在加载书架…</p> : query.isError ? <div className="page-state"><p className="error" role="alert">{query.error.message}</p><Button variant="outline" onClick={() => void query.refetch()}>重试</Button></div> : query.data.length === 0 ? <div className="page-state"><h2>书架还是空的</h2><p className="muted">点击右上方“新增小说”，开始你的第一个故事。</p></div> : <div className="bookshelf-grid">{query.data.map((novel) =>
      <Link className="novel-card" to={`/novels/${novel.id}/edit`} key={novel.id} onContextMenu={(event) => openMenu(event, novel)} onKeyDown={(event) => openMenu(event, novel)}>
        <NovelCover novel={novel} /><h2 title={novel.name}>{novel.name}</h2>
      </Link>)}</div>}
    {menu && <ContextMenu position={menu} label={`${menu.novel.name}操作`} onClose={(restore) => { if (restore) menu.opener?.focus(); setMenu(null); }} items={[
      { label: "删除", action: () => { setRemoval(menu.novel); setMenu(null); } },
      { label: "修改", action: () => navigate(`/novels/${menu.novel.id}/settings`) },
    ]} />}
    {removal && <ConfirmDialog title="删除小说" description={`确定删除《${removal.name}》？小说将移至首页回收站，卷、章节等内容将移至该小说的回收站。`}
      onCancel={() => setRemoval(null)} onConfirm={async () => { await removeNovel(removal.id); await refreshNovelContent(client, userId, removal.id); }} />}
  </>;
}
