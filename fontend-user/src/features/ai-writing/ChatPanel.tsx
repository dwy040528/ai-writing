import { useEffect, useRef, useState } from "react";
import { Button } from "../../shared/ui/button";
import { useChat, blankChat } from "./store";
import { useAuth } from "../auth";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { chatKeys, listConversations, getConversation, listModels, removeConversation, type AiModelOption, type ChatPhase, type Conversation } from "./api";
import { listPlotOutlines, outlineKeys } from "../novel/plotOutlineApi";
import { ConfirmDialog, Modal } from "../../shared/ui/Modal";
import { refreshNovelContent } from "../novel/trashApi";
import { ChatMarkdown } from "./ChatMarkdown";
import { AdoptReply } from "./AdoptReply";

const emptyModels: AiModelOption[] = [];
const phaseText: Record<ChatPhase, string> = {
  processing: "正在处理请求…",
  searching_outline: "正在检索小说资料…",
  reading_outline: "正在读取大纲…",
  outline_ready: "资料处理完成，正在准备回复…",
  knowledge_unavailable: "部分资料无法获取，正在准备回复…",
};

export function ChatPanel({ novelId, novelName, scope }: {
  novelId: string; novelName: string; scope: string;
}) {
  const [chooseOutline, setChooseOutline] = useState(false);
  const [removal, setRemoval] = useState<Conversation | null>(null);
  const { turns, input, error, busy, view, conversationId, model, outlineReference } = useChat((state) => state.sessions[scope] ?? blankChat);
  const sessionModels = useChat((state) => state.sessions[scope]?.models);
  const userId = useAuth((state) => state.user?.userId ?? "");
  const client = useQueryClient();
  const models = useQuery({ queryKey: ["ai-models", userId],
    queryFn: ({ signal }) => listModels(signal), enabled: !!userId });
  const availableModels = models.isSuccess ? models.data : emptyModels;
  useEffect(() => {
    if (sessionModels && sessionModels !== availableModels) useChat.getState().setModels(scope, availableModels);
  }, [scope, sessionModels, availableModels]);
  const canSend = models.isSuccess && !!model && models.data.some((item) => item.provider === model.provider && item.modelName === model.modelName);
  const mounted = useRef(false);
  useEffect(() => { mounted.current = true; return () => { mounted.current = false; }; }, []);
  const list = useQuery({ queryKey: chatKeys.list(userId, novelId),
    queryFn: ({ signal }) => listConversations(novelId, signal), enabled: view === "history" && !!userId });
  const load = useMutation({
    mutationFn: (id: string) => client.fetchQuery({ queryKey: chatKeys.detail(userId, novelId, id),
      queryFn: ({ signal }) => getConversation(novelId, id, signal), staleTime: 0 }),
    onSuccess: (detail) => {
      if (mounted.current) useChat.getState().select(scope, detail);
    },
  });
  const setInput = (value: string) => useChat.getState().setInput(scope, value);
  const stop = () => useChat.getState().stop(scope);
  const send = async () => {
    if (!canSend) return;
    await useChat.getState().send(scope, novelId);
    void client.invalidateQueries({ queryKey: chatKeys.list(userId, novelId) });
  };
  const history = view === "history";
  const bottom = useRef<HTMLDivElement>(null);
  useEffect(() => {
    bottom.current?.scrollIntoView({ block: "end" });
  }, [turns, view]);
  return (
    <section id="ai-chat-panel" className="chat-panel" aria-label="AI 对话">
      <header>
        <strong>{novelName} · {history ? "历史会话" : "AI 对话"}</strong>
        <div className="chat-header-actions">
          <button type="button" className="chat-new" aria-label="新建会话" title="新建会话" disabled={busy || load.isPending} onClick={() => { load.reset(); useChat.getState().newConversation(scope); }}>
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" aria-hidden="true"><path d="M12 4v16M4 12h16" /></svg>
          </button>
          <button type="button" className="chat-history" aria-label="历史对话记录" title="历史对话记录" disabled={load.isPending} aria-pressed={history} onClick={() => { load.reset(); useChat.getState().setView(scope, history ? "chat" : "history"); }}>
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
              <circle cx="12" cy="12" r="9" />
              <path d="M12 7v5l3 2" />
            </svg>
          </button>
          <button type="button" className="chat-close" aria-label="关闭 AI 对话" onClick={() => window.close()}>
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" aria-hidden="true">
              <path d="m6 6 12 12M18 6 6 18" />
            </svg>
          </button>
        </div>
      </header>
      {removal && <ConfirmDialog title="删除对话"
        description={`确定删除“${removal.title}”？对话及消息将移至本小说的回收站。`}
        onCancel={() => setRemoval(null)} onConfirm={async () => {
          await removeConversation(novelId, removal.id);
          client.removeQueries({ queryKey: chatKeys.detail(userId, novelId, removal.id) });
          useChat.getState().forgetConversation(scope, removal.id);
          await refreshNovelContent(client, userId, novelId);
        }} />}
      {history ? <div className="chat-history-list">
        <button type="button" className="chat-history-back" disabled={load.isPending} onClick={() => useChat.getState().setView(scope, "chat")}>← 返回对话</button>
        {busy && <div className="chat-history-busy"><p role="status">请等待回复完成或先停止生成</p><Button variant="outline" onClick={stop}>停止生成</Button></div>}
        {list.isPending ? <p role="status">正在加载历史会话…</p> : list.isError ? <div><p className="error" role="alert">{list.error.message}</p><Button variant="outline" onClick={() => void list.refetch()}>重试</Button></div> : <>
          {!list.data.length && <p className="chat-history-empty">无记录</p>}
          {list.data.map((conversation) => <div key={conversation.id} className="chat-history-row">
            <button type="button" className="chat-history-item" disabled={busy || load.isPending} aria-current={conversation.id === conversationId ? "true" : undefined} onClick={() => load.mutate(conversation.id)}>
              <span className="chat-history-title">{conversation.title}</span>
              <span className="chat-history-meta"><time dateTime={conversation.lastMessageAt ?? undefined}>{conversation.lastMessageAt ? new Date(conversation.lastMessageAt).toLocaleString("zh-CN", { hour12: false }) : ""}</time>{conversation.id === conversationId && <span>当前会话</span>}</span>
            </button>
            <Button type="button" variant="outline" disabled={load.isPending || (busy && conversation.id === conversationId)}
              aria-label={`删除对话${conversation.title}`} onClick={() => setRemoval(conversation)}>删除</Button>
          </div>)}
        </>}
        {load.isPending && <p role="status">正在加载对话…</p>}
        {load.isError && <p className="error" role="alert">{load.error.message}，请重新点击会话重试。</p>}
      </div> : <>
      <div className="messages" aria-label="对话记录">
        <div className="message-inner">
          {!turns.length && (
            <div className="empty">
              <span className="brand-mark">文</span>
              <h2>今天，想聊些什么？</h2>
              <p className="muted">分享一个想法，或从一个问题开始。</p>
            </div>
          )}
          {turns.map((turn) => (
            <section key={turn.id} className="turn">
              <article className="message user">
                <span className="message-name">你</span>
                <div>{turn.input}</div>
              </article>
              <article className="message assistant">
                <span className="message-name">AI</span>
                {turn.output ? <ChatMarkdown content={turn.output} /> : turn.status === "pending"
                  ? <div role="status">{phaseText[turn.phase ?? "processing"]}</div> : <div>未生成回复</div>}
                {turn.status === "pending" && turn.output && (
                  <span className="muted">正在生成…</span>
                )}
                {turn.status === "done" && turn.output.trim() && <AdoptReply text={turn.output} novelId={novelId} userId={userId} />}
                {turn.error && (
                  <p className="error" role="status">
                    {turn.error}
                  </p>
                )}
              </article>
            </section>
          ))}
          <div ref={bottom} />
        </div>
      </div>
      <div className="composer-area">
        <form
          className="composer"
          onSubmit={(event) => {
            event.preventDefault();
            void send();
          }}
        >
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
          <label className="sr-only" htmlFor="message">
            输入消息
          </label>
          <textarea
            id="message"
            placeholder="输入消息，与 AI 对话…"
            value={input}
            maxLength={8000}
            onChange={(event) => setInput(event.target.value)}
            onKeyDown={(event) => {
              if (
                event.key === "Enter" &&
                !event.shiftKey &&
                !event.nativeEvent.isComposing &&
                event.keyCode !== 229
              ) {
                event.preventDefault();
                void send();
              }
            }}
          />
          <div className="chat-outline-reference">
            {outlineReference && <span className="muted" title={outlineReference.title}>引用已保存大纲 · {outlineReference.title}</span>}
            <Button type="button" variant="outline" disabled={busy} onClick={() => setChooseOutline(true)}>引用大纲</Button>
            {outlineReference && <Button type="button" variant="outline" disabled={busy}
              onClick={() => useChat.getState().setOutlineReference(scope, null)}>取消引用</Button>}
          </div>
          {models.isError && <p className="error" role="alert">模型加载失败：{models.error.message} <button type="button" onClick={() => void models.refetch()}>重试</button></p>}
          {models.isSuccess && !models.data.length && <p className="muted" role="status">暂无可用模型，请检查后端模型配置。<button type="button" disabled={models.isFetching} onClick={() => void models.refetch()}>重新加载</button></p>}
          <div className="composer-actions">
            <span className="muted">Enter 发送 · Shift + Enter 换行</span>
            <div className="actions">
              <select className="chat-model-select" aria-label="选择 AI 模型" title={model ? `${model.modelName} · ${model.provider}` : undefined}
                disabled={busy || !models.isSuccess || !models.data.length}
                value={canSend && model ? JSON.stringify([model.provider, model.modelName]) : ""}
                onChange={(event) => {
                  const selected = models.data?.find((item) => JSON.stringify([item.provider, item.modelName]) === event.target.value);
                  if (selected) useChat.getState().setModel(scope, selected);
                }}>
                {!canSend && <option value="">{models.isPending ? "正在加载模型…" : models.isError ? "模型加载失败" : models.data.length ? "正在准备模型…" : "暂无可用模型"}</option>}
                {models.data?.map((item) => <option key={JSON.stringify([item.provider, item.modelName])} value={JSON.stringify([item.provider, item.modelName])}>{item.modelName} · {item.provider}</option>)}
              </select>
              {busy ? (
                <Button
                  type="button"
                  onClick={stop}
                >
                  停止生成
                </Button>
              ) : (
                <Button disabled={!input.trim() || !canSend} type="submit">
                  发送 ↑
                </Button>
              )}
            </div>
          </div>
        </form>
        <p className="footnote">AI 生成内容仅供参考 · 已保存会话可从历史记录恢复</p>
      </div>
      </>}
      {chooseOutline && <OutlinePicker novelId={novelId} userId={userId} onClose={() => setChooseOutline(false)}
        onSelect={(outline) => {
          useChat.getState().setOutlineReference(scope, outline);
          setChooseOutline(false);
        }} />}
    </section>
  );
}

function OutlinePicker({ novelId, userId, onClose, onSelect }: {
  novelId: string;
  userId: string;
  onClose: () => void;
  onSelect: (outline: { id: string; title: string }) => void;
}) {
  const outlines = useQuery({
    queryKey: outlineKeys.list(userId, novelId),
    queryFn: ({ signal }) => listPlotOutlines(novelId, signal),
    refetchOnMount: "always",
  });
  const [selectedId, setSelectedId] = useState("");
  const selected = outlines.data?.find((outline) => outline.id === selectedId);

  return <Modal title="引用大纲" busy={false} onCancel={onClose}>
    <form className="outline-create-form" onSubmit={(event) => {
      event.preventDefault();
      if (selected && outlines.isSuccess && !outlines.isFetching) {
        onSelect({ id: selected.id, title: selected.title });
      }
    }}>
      {outlines.isFetching ? <p role="status">正在加载大纲…</p> : outlines.isError ?
        <p className="error" role="alert">{outlines.error.message} <button type="button" onClick={() => void outlines.refetch()}>重试</button></p> :
        outlines.data?.length ? <label>已保存大纲
          <select autoFocus value={selectedId} onChange={(event) => setSelectedId(event.target.value)}>
            <option value="">请选择大纲</option>
            {outlines.data.map((outline) => <option key={outline.id} value={outline.id}>{outline.title}</option>)}
          </select>
        </label> : <p>暂无已保存大纲</p>}
      <div className="chapter-create-actions">
        <Button type="button" variant="outline" onClick={onClose}>取消</Button>
        <Button type="submit" disabled={!selected || !outlines.isSuccess || outlines.isFetching}>确认引用</Button>
      </div>
    </form>
  </Modal>;
}
