import { create } from "zustand";
import { useAuth } from "../auth";
import { createConversation, streamChat, type ConversationDetail, type AiModelOption, type ChatPhase } from "./api";

interface OutlineReference { id: string; title: string }

export interface Turn {
  id: string;
  input: string;
  output: string;
  status: "pending" | "done" | "failed" | "cancelled";
  phase?: ChatPhase;
  error?: string;
}
interface Session {
  models: AiModelOption[];
  model: AiModelOption | null;
  conversationId: string | null;
  turns: Turn[];
  input: string;
  outlineReference: OutlineReference | null;
  error: string;
  busy: boolean;
  view: "chat" | "history";
}
const emptySession = (): Session => ({ models: [], model: null, conversationId: null, turns: [], input: "", outlineReference: null, error: "", busy: false, view: "chat" });
export const blankChat = emptySession();
interface ChatState {
  sessions: Record<string, Session>;
  setModels: (scope: string, models: AiModelOption[]) => void;
  setModel: (scope: string, model: AiModelOption) => void;
  enter: (scope: string) => void;
  leave: (scope: string) => void;
  setInput: (scope: string, input: string) => void;
  setOutlineReference: (scope: string, reference: OutlineReference | null) => void;
  setView: (scope: string, view: Session["view"]) => void;
  newConversation: (scope: string) => void;
  forgetConversation: (scope: string, conversationId: string) => void;
  select: (scope: string, detail: ConversationDetail) => void;
  send: (scope: string, novelId: string) => Promise<void>;
  stop: (scope: string) => void;
  reset: () => void;
}
const controllers = new Map<string, AbortController>();
const abandoned = new Set<string>();
export const useChat = create<ChatState>((set, get) => {
  const patch = (scope: string, values: Partial<Session>) => set((state) => {
    const session = state.sessions[scope];
    return session ? { sessions: { ...state.sessions, [scope]: { ...session, ...values } } } : state;
  });
  const remove = (scope: string) => set((state) => {
    const sessions = { ...state.sessions };
    delete sessions[scope];
    return { sessions };
  });
  return {
    sessions: {},
    setModels: (scope, models) => {
      const current = get().sessions[scope]?.model;
      const model = models.find((item) => item.provider === current?.provider && item.modelName === current.modelName) ?? models[0] ?? null;
      patch(scope, { models, model });
    },
    setModel: (scope, model) => {
      const session = get().sessions[scope];
      if (session && !session.busy && session.models.some((item) => item.provider === model.provider && item.modelName === model.modelName)) {
        patch(scope, { model });
      }
    },
    enter: (scope) => {
      abandoned.delete(scope);
      if (!get().sessions[scope]) patchNew(scope);
    },
    leave: (scope) => {
      if (controllers.has(scope)) abandoned.add(scope);
      else remove(scope);
    },
    setInput: (scope, input) => patch(scope, { input }),
    setOutlineReference: (scope, outlineReference) => {
      if (!get().sessions[scope]?.busy) patch(scope, { outlineReference });
    },
    setView: (scope, view) => patch(scope, { view }),
    newConversation: (scope) => {
      if (!get().sessions[scope]?.busy) patchNew(scope);
    },
    forgetConversation: (scope, conversationId) => {
      const session = get().sessions[scope];
      if (session?.conversationId === conversationId && !session.busy) {
        patch(scope, { conversationId: null, turns: [], error: "" });
      }
    },
    select: (scope, detail) => {
      const session = get().sessions[scope];
      if (!session || session.busy) return;
      const users = detail.messages.filter((message) => message.role === "user");
      const turns: Turn[] = users.map((user) => {
        const reply = detail.messages.find((message) => message.role === "assistant" && message.parentMessageId === user.id);
        return { id: user.id, input: user.content, output: reply?.content ?? "",
          status: reply?.status === "completed" ? "done" : "failed",
          error: reply?.status === "completed" ? undefined : reply?.status === "generating" ? "回复仍在生成，请稍后从历史记录重新加载" : "此回复未完成" };
      });
      patch(scope, { conversationId: detail.conversation.id, turns, input: "", outlineReference: null, error: "", view: "chat" });
    },
    stop: (scope) => controllers.get(scope)?.abort(),
    reset: () => {
      const previous = [...controllers.values()];
      controllers.clear(); abandoned.clear();
      previous.forEach((abort) => abort.abort());
      set({ sessions: {} });
    },
    send: async (scope, novelId) => {
      const session = get().sessions[scope];
      if (!session || controllers.has(scope) || !session.input.trim() || !session.model
          || !session.models.some((item) => item.provider === session.model?.provider && item.modelName === session.model.modelName)) return;
      const model = { ...session.model };
      const content = session.input;
      const outlineReference = session.outlineReference;
      const abort = new AbortController();
      controllers.set(scope, abort);
      patch(scope, { busy: true, error: "", input: "", outlineReference: null });
      const valid = () => controllers.get(scope) === abort;
      let turnId: string | null = null;
      let conversationId = session.conversationId;
      const update = (values: Partial<Turn>) => {
        if (!valid()) return;
        const current = get().sessions[scope];
        if (current) patch(scope, { turns: current.turns.map((turn) => turn.id === turnId ? { ...turn, ...values } : turn) });
      };
      const timer = window.setTimeout(() => abort.abort(new Error("回复超时，请重试")), 185000);
      try {
        if (!conversationId) {
          const created = await createConversation(novelId, abort.signal);
          if (!valid()) return;
          conversationId = created.id;
          patch(scope, { conversationId });
        }
        if (!valid() || abort.signal.aborted) throw abort.signal.reason;
        turnId = crypto.randomUUID();
        patch(scope, { turns: [...session.turns, { id: turnId, input: content, output: "", status: "pending" }] });
        let output = "";
        await streamChat(novelId, conversationId, content, abort.signal, (text) => {
          output += text; update({ output });
        }, model, outlineReference?.id, (phase) => update({ phase }));
        if (abort.signal.aborted) throw abort.signal.reason;
        if (!output.trim()) throw new Error("AI 未返回回复，请重试");
        update({ status: "done" });
      } catch (cause) {
        if (!valid()) return;
        const error = abort.signal.aborted
          ? abort.signal.reason instanceof Error && abort.signal.reason.name !== "AbortError" ? abort.signal.reason.message : "已停止生成"
          : cause instanceof Error ? cause.message : "无法连接服务，请确认后端已启动";
        if (turnId) update({ status: abort.signal.aborted ? "cancelled" : "failed", error });
        else patch(scope, { error, input: get().sessions[scope]?.input || content, outlineReference });
      } finally {
        window.clearTimeout(timer);
        if (valid()) {
          controllers.delete(scope);
          patch(scope, { busy: false });
          if (abandoned.delete(scope)) remove(scope);
        }
      }
    },
  };
  function patchNew(scope: string) {
    set((state) => ({ sessions: { ...state.sessions, [scope]: { ...emptySession(), models: state.sessions[scope]?.models ?? [], model: state.sessions[scope]?.model ?? null } } }));
  }
});

useAuth.subscribe((state, previous) => {
  if ((previous.token && previous.token !== state.token) || previous.user?.userId !== state.user?.userId) useChat.getState().reset();
});
