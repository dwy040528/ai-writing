import { apiBase, expireSession, request } from "../../shared/http";
import { defaultEmbedding } from "../../shared/embedding";
import { readSse } from "../../shared/sse";
import { useAuth } from "../auth";
export interface AiModelOption { provider: string; modelName: string }
export const listModels = (signal: AbortSignal) => request<AiModelOption[]>("/api/ai/models", { method: "GET", signal });
export interface Conversation { id: string; title: string; lastMessageAt: string | null }
export interface ChatMessage { id: string; role: "user" | "assistant"; content: string; parentMessageId: string | null; status: "generating" | "completed" | "failed" }
export interface ConversationDetail { conversation: Conversation; messages: ChatMessage[] }
export type ChatPhase = "processing" | "searching_outline" | "reading_outline" | "outline_ready" | "knowledge_unavailable";
const base = (novelId: string) => `/api/novel/novels/${encodeURIComponent(novelId)}/conversations`;
export const removeConversation = (novelId: string, id: string) =>
  request<void>(`${base(novelId)}/${encodeURIComponent(id)}`, { method: "DELETE" });
export const chatKeys = {
  list: (userId: string, novelId: string) => ["chat", userId, novelId] as const,
  detail: (userId: string, novelId: string, id: string) => ["chat", userId, novelId, id] as const,
};
export const listConversations = (novelId: string, signal: AbortSignal) => request<Conversation[]>(base(novelId), { method: "GET", signal });
export const createConversation = (novelId: string, signal: AbortSignal) => request<Conversation>(base(novelId), { method: "POST", signal });
export const getConversation = (novelId: string, id: string, signal: AbortSignal) => request<ConversationDetail>(`${base(novelId)}/${encodeURIComponent(id)}`, { method: "GET", signal });
export async function streamChat(
  novelId: string,
  conversationId: string,
  content: string,
  signal: AbortSignal,
  onText: (text: string) => void,
  model: AiModelOption,
  outlineId?: string,
  onStatus?: (phase: ChatPhase) => void,
) {
  const response = await fetch(`${apiBase}${base(novelId)}/${encodeURIComponent(conversationId)}/stream`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Accept: "text/event-stream",
      Authorization: `Bearer ${useAuth.getState().token}`,
    },
    body: JSON.stringify({ content, ...model, outlineId, embedding: defaultEmbedding }),
    signal,
  });
  if (response.status === 401) {
    expireSession();
    throw new Error("登录已过期，请重新登录");
  }
  if (!response.ok) {
    const error = await response.json().catch(() => null);
    throw new Error(error?.msg || "发送失败，请稍后重试");
  }
  if (!response.headers.get("content-type")?.includes("text/event-stream"))
    throw new Error("服务响应格式错误");
  await readSse(response, (event, data) => {
    if (event === "delta" && typeof data.text === "string") onText(data.text);
    if (event === "status") {
      switch (data.phase) {
        case "processing": case "searching_outline": case "reading_outline": case "outline_ready": case "knowledge_unavailable":
          onStatus?.(data.phase);
      }
    }
    if (event === "error")
      throw new Error(typeof data.msg === "string" ? data.msg : "AI 回复失败");
  });
}
