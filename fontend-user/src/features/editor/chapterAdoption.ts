import { useEffect, type RefObject } from "react";
import type { ChapterBodyHandle, InsertionTarget } from "./ChapterBody";

type Scope = { userId: string; novelId: string };
export type AdoptionRequest = Scope & { id: string } & (
  { type: "prepare" } | { type: "commit"; token: string; text: string }
);
export type AdoptionReply = {
  id: string;
  result: { error: string } | { token: string; title: string; mode: "append" | "insert" | "replace" } | { adopted: true };
};

export const adoptionRequest = "ai-writing:chapter-adoption-request";
export const adoptionReply = "ai-writing:chapter-adoption-reply";

/** 在正文窗口处理来自同一小说对话窗口的采纳请求。 */
export function useChapterAdoption({ userId, novelId, enabled, body, getChapter }: Scope & {
  enabled: boolean;
  body: RefObject<ChapterBodyHandle | null>;
  getChapter: () => { id: string; title: string } | undefined;
}) {
  useEffect(() => {
    if (!enabled || !userId) return;
    let pending: { source: Window; token: string; chapterId: string; target: InsertionTarget } | undefined;

    function adopt(event: MessageEvent) {
      if (event.origin !== location.origin || event.data?.channel !== adoptionRequest || !event.source) return;
      const source = event.source as Window;
      try {
        if (source.opener !== window || source.location.hash !== "#/novels/" + encodeURIComponent(novelId) + "/chat") return;
      } catch { return; }
      const request = event.data.request as AdoptionRequest | undefined;
      if (!request || request.userId !== userId || request.novelId !== novelId || typeof request.id !== "string") return;
      const send = (result: AdoptionReply["result"]) => source.postMessage({
        channel: adoptionReply, reply: { id: request.id, result },
      }, location.origin);
      const chapter = getChapter();
      const editor = body.current;
      if (!chapter || !editor) { send({ error: "请在正文窗口打开一个可编辑的章节" }); return; }

      // 预览阶段记录目标，确认阶段只接受该窗口和章节对应的一次性令牌。
      if (request.type === "prepare") {
        const target = editor.prepareInsertion();
        if (!target) { send({ error: "正文暂时不可编辑，请稍后重试" }); return; }
        const token = crypto.randomUUID();
        pending = { source, token, chapterId: chapter.id, target };
        const { anchor, focus } = target.range;
        send({ token, title: chapter.title, mode: target.append ? "append" :
          anchor.paragraph === focus.paragraph && anchor.offset === focus.offset ? "insert" : "replace" });
      } else if (request.type === "commit") {
        const intent = pending;
        if (!intent || intent.source !== source || intent.token !== request.token || intent.chapterId !== chapter.id) {
          send({ error: "目标章节或选区已变化，请重新选择采纳位置" });
          return;
        }
        pending = undefined;
        if (typeof request.text !== "string" || !request.text.trim() || request.text.length > 1_000_000) {
          send({ error: "回复为空或超出正文长度限制" });
          return;
        }
        const error = editor.insertGenerated(request.text, intent.target);
        send(error ? { error } : { adopted: true });
      }
    }

    window.addEventListener("message", adopt);
    return () => window.removeEventListener("message", adopt);
  }, [body, enabled, getChapter, novelId, userId]);
}
