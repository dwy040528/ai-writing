import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { useAuth } from "../auth";
import { createConversation, streamChat, type ConversationDetail } from "./api";
import { useChat } from "./store";

vi.mock("./api", () => ({ streamChat: vi.fn(), createConversation: vi.fn() }));
vi.mock("../auth", async () => {
  const { create } = await import("zustand");
  return { useAuth: create(() => ({ token: "test", user: null })) };
});
const scope = "workspace";
const state = () => useChat.getState().sessions[scope];
const detail: ConversationDetail = { conversation: { id: "saved", title: "历史", lastMessageAt: null }, messages: [
  { id: "1", role: "user", content: "旧问题", parentMessageId: null, status: "completed" },
  { id: "2", role: "assistant", content: "部分内容", parentMessageId: "1", status: "failed" },
] };
beforeEach(() => {
  vi.stubGlobal("window", globalThis);
  useChat.getState().reset(); useChat.getState().enter(scope);
  useChat.getState().setModels(scope, [{ provider: "deepseek", modelName: "deepseek-flash" }, { provider: "deepseek", modelName: "deepseek-v4-pro" }]);
  vi.mocked(createConversation).mockReset().mockResolvedValue({ id: "new", title: "新对话", lastMessageAt: null });
  vi.mocked(streamChat).mockReset().mockImplementation(async (_novel, _id, _content, _signal, onText) => onText("回复"));
});
afterEach(() => { useChat.getState().reset(); vi.unstubAllGlobals(); });

describe("novel conversation session", () => {
  it("defaults to first model and preserves selection across conversations", async () => {
    expect(state().model?.modelName).toBe("deepseek-flash");
    useChat.getState().setModel(scope, state().models[1]);
    useChat.getState().newConversation(scope);
    useChat.getState().select(scope, detail);
    useChat.getState().setInput(scope, "切换模型");
    await useChat.getState().send(scope, "book");
    expect(vi.mocked(streamChat).mock.calls[0][5]).toEqual({ provider: "deepseek", modelName: "deepseek-v4-pro" });
  });
  it("blocks unavailable models without losing draft, and falls back when selection disappears", async () => {
    useChat.getState().setModel(scope, state().models[1]);
    useChat.getState().setModels(scope, [state().models[0]]);
    expect(state().model?.modelName).toBe("deepseek-flash");
    useChat.getState().setModels(scope, []);
    useChat.getState().setInput(scope, "草稿");
    await useChat.getState().send(scope, "book");
    expect(createConversation).not.toHaveBeenCalled();
    expect(streamChat).not.toHaveBeenCalled();
    expect(state().input).toBe("草稿");
  });

  it("creates only on first send and sends text without browser history", async () => {
    useChat.getState().newConversation(scope); useChat.getState().newConversation(scope);
    expect(createConversation).not.toHaveBeenCalled();
    const outline = { id: "9007199254740993", title: "作品大纲" };
    useChat.getState().setOutlineReference(scope, outline);
    useChat.getState().setInput(scope, " 第一轮 "); await useChat.getState().send(scope, "book");
    expect(vi.mocked(streamChat).mock.calls[0][2]).toBe(" 第一轮 ");
    expect(vi.mocked(streamChat).mock.calls[0][6]).toBe(outline.id);
    expect(state().outlineReference).toBeNull();
    useChat.getState().setOutlineReference(scope, outline);
    useChat.getState().setOutlineReference(scope, null);
    useChat.getState().setInput(scope, "第二轮"); await useChat.getState().send(scope, "book");
    expect(createConversation).toHaveBeenCalledTimes(1);
    expect(vi.mocked(streamChat).mock.calls[1].slice(0, 3)).toEqual(["book", "new", "第二轮"]);
    expect(vi.mocked(streamChat).mock.calls[1][6]).toBeUndefined();
    expect(state().turns).toHaveLength(2);
  });
  it("loads partial history and continues the selected conversation", async () => {
    useChat.getState().select(scope, detail);
    expect(state().turns[0]).toMatchObject({ output: "部分内容", status: "failed" });
    useChat.getState().setInput(scope, "继续"); await useChat.getState().send(scope, "book");
    expect(createConversation).not.toHaveBeenCalled();
    expect(vi.mocked(streamChat).mock.calls[0].slice(0, 3)).toEqual(["book", "saved", "继续"]);
  });
  it("keeps a newly typed draft while the first conversation is being created", async () => {
    let finish = () => {};
    vi.mocked(createConversation).mockImplementationOnce(() => new Promise((resolve) => {
      finish = () => resolve({ id: "created", title: "新对话", lastMessageAt: null });
    }));
    useChat.getState().setInput(scope, "首次发送");
    const pending = useChat.getState().send(scope, "book");
    expect(state().input).toBe("");
    useChat.getState().setInput(scope, "下一条草稿");
    finish(); await pending;
    expect(state().input).toBe("下一条草稿");
  });
  it("blocks selection and new sessions during generation while allowing history view", async () => {
    let finish = () => {};
    vi.mocked(streamChat).mockImplementationOnce(async (_novel, _id, _content, _signal, onText) => {
      onText("回复"); await new Promise<void>((resolve) => { finish = resolve; });
    });
    useChat.getState().setInput(scope, "生成"); const pending = useChat.getState().send(scope, "book");
    await vi.waitFor(() => expect(streamChat).toHaveBeenCalled());
    useChat.getState().newConversation(scope); useChat.getState().select(scope, detail);
    useChat.getState().setModel(scope, state().models[1]);
    expect(state().model?.modelName).toBe("deepseek-flash");
    expect(state().conversationId).toBe("new");
    useChat.getState().setView(scope, "history"); expect(state().view).toBe("history");
    finish(); await pending; expect(state().turns[0].status).toBe("done");
  });
  it("separates workspaces and permits background completion after leaving", async () => {
    let finish = () => {};
    vi.mocked(streamChat).mockImplementationOnce(async (_novel, _id, _content, _signal, onText) => {
      await new Promise<void>((resolve) => { finish = resolve; }); onText("原小说回复");
    });
    useChat.getState().setInput(scope, "原小说"); const pending = useChat.getState().send(scope, "book");
    await vi.waitFor(() => expect(streamChat).toHaveBeenCalled());
    useChat.getState().leave(scope); useChat.getState().enter("other");
    finish(); await pending;
    expect(state()).toBeUndefined();
    expect(useChat.getState().sessions.other.turns).toEqual([]);
  });
  it("aborts on account change and ignores old callbacks", async () => {
    let finish = () => {}; let lateText: (text: string) => void = () => {};
    vi.mocked(streamChat).mockImplementationOnce((_novel, _id, _content, _signal, onText) => {
      lateText = onText; return new Promise<void>((resolve) => { finish = resolve; });
    });
    useChat.getState().setInput(scope, "旧请求"); const pending = useChat.getState().send(scope, "book");
    await vi.waitFor(() => expect(streamChat).toHaveBeenCalled());
    const signal = vi.mocked(streamChat).mock.calls[0][3];
    useAuth.setState({ token: "other-account" }); expect(signal.aborted).toBe(true);
    useChat.getState().enter(scope); lateText("过期内容"); finish(); await pending;
    expect(state().turns).toEqual([]); expect(state().busy).toBe(false);
  });
});
