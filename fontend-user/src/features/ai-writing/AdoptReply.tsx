import { useState } from "react";
import { Button } from "../../shared/ui/button";
import { Modal } from "../../shared/ui/Modal";
import { adoptionReply, adoptionRequest, type AdoptionReply, type AdoptionRequest } from "../editor/chapterAdoption";

type Action = Omit<Extract<AdoptionRequest, { type: "commit" }>, "id"> | Omit<Extract<AdoptionRequest, { type: "prepare" }>, "id">;

function askEditor(action: Action): Promise<Exclude<AdoptionReply["result"], { error: string }>> {
  return new Promise((resolve, reject) => {
    const opener = window.opener as Window | null;
    if (!opener || opener.closed) { reject(new Error("请从正文工具栏打开 AI 对话")); return; }
    const id = crypto.randomUUID();
    const stop = () => {
      window.clearTimeout(timeout);
      window.removeEventListener("message", receive);
    };
    const timeout = window.setTimeout(() => {
      stop();
      reject(new Error("正文窗口未响应，请打开目标章节后重试"));
    }, 2500);
    function receive(event: MessageEvent) {
      if (event.origin !== location.origin || event.source !== opener || event.data?.channel !== adoptionReply) return;
      const reply = event.data.reply as AdoptionReply | undefined;
      if (!reply || reply.id !== id) return;
      stop();
      if ("error" in reply.result) reject(new Error(reply.result.error));
      else resolve(reply.result);
    }
    window.addEventListener("message", receive);
    opener.postMessage({ channel: adoptionRequest, request: { ...action, id } }, location.origin);
  });
}

const modeLabel = { append: "追加到章末", insert: "插入光标处", replace: "替换选区" };

/** 展示待采纳文本、目标章节和写入方式，用户确认后才提交。 */
export function AdoptReply({ text, novelId, userId }: { text: string; novelId: string; userId: string }) {
  const [target, setTarget] = useState<Extract<AdoptionReply["result"], { token: string }>>();
  const [status, setStatus] = useState<"idle" | "preparing" | "committing" | "done">("idle");
  const [error, setError] = useState("");
  const committing = status === "committing";
  return <div className="chat-adopt">
    <Button type="button" variant="outline" disabled={status === "preparing"} onClick={async () => {
      setStatus("preparing");
      setError("");
      try {
        const result = await askEditor({ type: "prepare", novelId, userId });
        if ("token" in result) setTarget(result);
      } catch (err) { setError(err instanceof Error ? err.message : "无法连接正文窗口"); }
      finally { setStatus("idle"); }
    }}>采纳到正文</Button>
    {status === "done" && <span className="muted" role="status">已写入正文</span>}
    {error && <p className="error" role="alert">{error}</p>}
    {target && <Modal title="采纳到正文" busy={committing} onCancel={() => setTarget(undefined)}>
      <p>{target.title} · {modeLabel[target.mode]}</p>
      <pre className="chat-adopt-preview">{text}</pre>
      <div className="chapter-create-actions">
        <Button type="button" variant="outline" disabled={committing} onClick={() => setTarget(undefined)}>取消</Button>
        <Button type="button" disabled={committing} onClick={async () => {
          setStatus("committing");
          setError("");
          try {
            await askEditor({ type: "commit", text, novelId, userId, token: target.token });
            setStatus("done");
          } catch (err) {
            setError(err instanceof Error ? err.message : "采纳失败，请重试");
            setStatus("idle");
          } finally { setTarget(undefined); }
        }}>{committing ? "正在写入…" : "确认采纳"}</Button>
      </div>
    </Modal>}
  </div>;
}
