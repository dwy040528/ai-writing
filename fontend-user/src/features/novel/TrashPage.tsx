import { useState, type ReactNode } from "react";
import { useMutation, useQuery, useQueryClient, type UseQueryResult } from "@tanstack/react-query";
import { useAuth } from "../auth";
import { Button } from "../../shared/ui/button";
import { Modal } from "../../shared/ui/Modal";
import {
  listTrashedNovels, listTrashedContent, refreshNovelContent, restoreNovel, restoreContent,
  trashKeys, type TrashedNovel, type TrashedContent,
} from "./trashApi";

const typeNames = { novel: "小说", volume: "卷", chapter: "章节", outline: "大纲", character: "人物卡", conversation: "对话" };
const contentKey = (item: TrashedContent) => `${item.type}-${item.id}`;

function TrashResults<T>({ query, children }: { query: UseQueryResult<T[]>; children: (items: T[]) => ReactNode }) {
  if (query.isPending) return <p role="status">正在加载回收站…</p>;
  if (query.isError) return <div className="page-state">
    <p className="error" role="alert">{query.error.message}</p>
    <Button variant="outline" onClick={() => void query.refetch()}>重试</Button>
  </div>;
  if (query.data.length === 0) return <p className="muted">回收站为空</p>;
  return children(query.data);
}

function TrashRow({ item, children, selection }: { item: TrashedNovel | TrashedContent; children: ReactNode; selection?: ReactNode }) {
  return <li className="trash-row">
    {selection}
    <span className="trash-kind">{typeNames[item.type]}</span>
    <span className="trash-name" title={item.name}>{item.name}</span>
    <time className="trash-time" dateTime={item.trashedAt}>{item.trashedAt.replace("T", " ").slice(0, 16)}</time>
    {children}
  </li>;
}

export function TrashPage() {
  const userId = useAuth((state) => state.user?.userId ?? "");
  const client = useQueryClient();
  const query = useQuery({ queryKey: trashKeys.home(userId), queryFn: ({ signal }) => listTrashedNovels(signal) });
  const [restoring, setRestoring] = useState<TrashedNovel | null>(null);
  const [notice, setNotice] = useState("");
  const mutation = useMutation({
    mutationFn: async (item: TrashedNovel) => {
      await restoreNovel(item.id);
      await refreshNovelContent(client, userId, item.id);
      return item;
    },
    onSuccess: (item) => {
      setRestoring(null);
      setNotice(`已还原《${item.name}》`);
    },
  });
  const close = () => { setRestoring(null); mutation.reset(); };
  return <>
    <header className="page-heading"><h1>回收站</h1><p className="muted">在这里还原已删除的小说。</p></header>
    {notice && <p role="status">{notice}</p>}
    <TrashResults query={query}>{(items) => <ul className="trash-list" aria-label="已删除的小说">
      {items.map((item) => <TrashRow key={item.id} item={item}>
        <Button variant="outline" aria-label={`还原${item.name}`} onClick={() => { setNotice(""); setRestoring(item); }}>还原</Button>
      </TrashRow>)}
    </ul>}</TrashResults>
    {restoring && <Modal title="还原小说" busy={mutation.isPending} onCancel={close}>
      <p>还原《{restoring.name}》到书架？卷、章节等内容可在写作页的回收站中单独或批量还原。</p>
      {mutation.error && <p role="alert" className="error">{mutation.error.message}</p>}
      <div className="chapter-create-actions">
        <Button variant="outline" disabled={mutation.isPending} onClick={close}>取消</Button>
        <Button disabled={mutation.isPending} onClick={() => mutation.mutate(restoring)}>{mutation.isPending ? "正在还原…" : "确认还原"}</Button>
      </div>
    </Modal>}
  </>;
}

export function NovelTrashDialog({ novelId, onClose }: { novelId: string; onClose: () => void }) {
  const userId = useAuth((state) => state.user?.userId ?? "");
  const client = useQueryClient();
  const [selected, setSelected] = useState(() => new Set<string>());
  const [notice, setNotice] = useState("");
  const query = useQuery({ queryKey: trashKeys.novel(userId, novelId), queryFn: ({ signal }) => listTrashedContent(novelId, signal) });
  const mutation = useMutation({
    mutationFn: async (items: TrashedContent[]) => {
      try {
        await restoreContent(novelId, items);
      } catch (error) {
        await query.refetch();
        throw error;
      }
      await refreshNovelContent(client, userId, novelId);
    },
    onSuccess: (_, items) => {
      const restored = new Set(items.map(contentKey));
      setSelected((current) => new Set([...current].filter((key) => !restored.has(key))));
      setNotice(items.length === 1 ? `已还原“${items[0].name}”` : `已还原 ${items.length} 项内容`);
    },
  });
  const pending = mutation.isPending;
  const restore = (items: TrashedContent[]) => {
    setNotice("");
    mutation.mutate(items);
  };
  return <Modal title="小说回收站" busy={pending} onCancel={onClose}>
    {notice && <p role="status">{notice}</p>}
    {mutation.error && <p role="alert" className="error">{mutation.error.message}</p>}
    <TrashResults query={query}>{(items) => {
      const selectedItems = items.filter((item) => selected.has(contentKey(item)));
      const allSelected = selectedItems.length === items.length;
      return <>
        <div className="trash-actions">
          <label><input type="checkbox" checked={allSelected} disabled={pending}
            onChange={(event) => setSelected(new Set(event.target.checked ? items.map(contentKey) : []))} /> 全选</label>
          <Button disabled={pending || !selectedItems.length} onClick={() => restore(selectedItems)}>
            {pending ? "正在还原…" : selectedItems.length ? `批量还原（${selectedItems.length}）` : "批量还原"}
          </Button>
        </div>
        <ul className="trash-list novel-trash-list" aria-label="已删除的内容">
          {items.map((item) => {
            const key = contentKey(item);
            return <TrashRow key={key} item={item} selection={<input type="checkbox" aria-label={`选择${item.name}`}
              checked={selected.has(key)} disabled={pending} onChange={(event) => {
                const checked = event.target.checked;
                setSelected((current) => {
                  const next = new Set(current);
                  if (checked) next.add(key);
                  else next.delete(key);
                  return next;
                });
              }} />}>
              <Button variant="outline" disabled={pending} aria-label={`还原${item.name}`} onClick={() => restore([item])}>还原</Button>
            </TrashRow>;
          })}
        </ul>
      </>;
    }}</TrashResults>
    <div className="chapter-create-actions">
      <Button variant="outline" disabled={pending} onClick={onClose}>关闭</Button>
    </div>
  </Modal>;
}
