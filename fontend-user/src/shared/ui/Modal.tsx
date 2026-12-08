import { useEffect, useId, useRef, useState, type ReactNode } from "react";
import { createPortal } from "react-dom";
import { Button } from "./button";

export function Modal({ title, busy, onCancel, children }: { title: string; busy: boolean; onCancel: () => void; children: ReactNode }) {
  const element = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  useEffect(() => { const node = element.current!; node.showModal(); return () => node.close(); }, []);
  return createPortal(<dialog ref={element} className="chapter-create-dialog action-dialog" aria-labelledby={titleId}
    onCancel={(event) => { event.preventDefault(); if (!busy) onCancel(); }}>
    <h2 id={titleId}>{title}</h2>{children}
  </dialog>, document.body);
}

export function ConfirmDialog({ title, description, confirmLabel = "确认删除", onCancel, onConfirm }: {
  title: string; description: string; confirmLabel?: string; onCancel: () => void; onConfirm: () => Promise<void>;
}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const submitted = useRef(false);
  return <Modal title={title} busy={busy} onCancel={onCancel}>
    <p>{description}</p>{error && <p role="alert" className="error">{error}</p>}
    <div className="chapter-create-actions">
      <Button type="button" variant="outline" disabled={busy} onClick={onCancel}>取消</Button>
      <Button type="button" disabled={busy} onClick={async () => {
        if (submitted.current) return;
        submitted.current = true; setBusy(true); setError("");
        try { await onConfirm(); onCancel(); }
        catch (err) { setError(err instanceof Error ? err.message : "操作失败，请重试"); }
        finally { submitted.current = false; setBusy(false); }
      }}>{busy ? "正在处理…" : confirmLabel}</Button>
    </div>
  </Modal>;
}
