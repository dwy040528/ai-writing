import { useRef, useState, type FormEvent } from "react";
import { Button } from "../../shared/ui/button";
import { Modal } from "../../shared/ui/Modal";

export function CharacterNameDialog({ initialName, onClose, onSubmit }: {
  initialName?: string;
  onClose: () => void;
  onSubmit: (name: string) => Promise<void>;
}) {
  const [name, setName] = useState(initialName ?? "");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const pending = useRef(false);
  const rename = initialName !== undefined;

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending.current) return;
    const trimmed = name.trim();
    if (!trimmed) { setError("请输入人物姓名"); return; }
    pending.current = true;
    setBusy(true);
    setError("");
    try {
      await onSubmit(trimmed);
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : "操作失败，请重试");
    } finally {
      pending.current = false;
      setBusy(false);
    }
  }

  return <Modal title={rename ? "重命名人物" : "新建人物"} busy={busy} onCancel={onClose}>
    <form className="outline-create-form" onSubmit={submit}>
      <label>人物姓名<input autoFocus maxLength={100} value={name} disabled={busy} onChange={(event) => setName(event.currentTarget.value)} /></label>
      {error && <p className="error" role="alert">{error}</p>}
      <div className="chapter-create-actions">
        <Button type="button" variant="outline" disabled={busy} onClick={onClose}>取消</Button>
        <Button type="submit" disabled={busy}>{busy ? "正在处理…" : rename ? "确认重命名" : "确认新建"}</Button>
      </div>
    </form>
  </Modal>;
}
