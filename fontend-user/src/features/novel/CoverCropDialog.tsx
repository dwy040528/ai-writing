import { useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { Button } from "../../shared/ui/button";
import { BlobImage } from "./NovelCover";

export interface CoverSource {
  file: File;
  width: number;
  height: number;
}

export function CoverCropDialog({ source, onConfirm, onCancel }: {
  source: CoverSource;
  onConfirm: (file: File) => void;
  onCancel: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const cropFrame = useRef<HTMLDivElement>(null);
  const drag = useRef<{ pointerId: number; startX: number; startY: number; x: number; y: number } | null>(null);
  const [zoom, setZoom] = useState(1);
  const [position, setPosition] = useState({ x: 0, y: 0 });
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  // Work in a 2 by 3 coordinate space so preview and output share the same crop.
  const scale = Math.max(2 / source.width, 3 / source.height) * zoom;
  const width = source.width * scale;
  const height = source.height * scale;
  const maxX = Math.max(0, (width - 2) / 2);
  const maxY = Math.max(0, (height - 3) / 2);
  const x = Math.max(-maxX, Math.min(maxX, position.x));
  const y = Math.max(-maxY, Math.min(maxY, position.y));

  useEffect(() => {
    const element = dialog.current!;
    element.showModal();
    return () => element.close();
  }, []);

  async function confirm() {
    if (saving) return;
    setSaving(true);
    setError("");
    try {
      const bitmap = await createImageBitmap(source.file);
      try {
        const cropWidth = 2 / scale;
        const cropHeight = 3 / scale;
        const canvas = document.createElement("canvas");
        const outputWidth = Math.min(1200, Math.max(2, Math.floor(cropWidth / 2) * 2));
        canvas.width = outputWidth;
        canvas.height = outputWidth * 3 / 2;
        const context = canvas.getContext("2d");
        if (!context) throw new Error("当前环境无法裁剪图片");
        context.drawImage(bitmap,
          (source.width - cropWidth) / 2 - x / scale,
          (source.height - cropHeight) / 2 - y / scale,
          cropWidth, cropHeight, 0, 0, canvas.width, canvas.height);
        const blob = await new Promise<Blob>((resolve, reject) => canvas.toBlob(
          (value) => value ? resolve(value) : reject(new Error("裁剪失败，请重试")), "image/png"));
        if (blob.size > 5 * 1024 * 1024) throw new Error("裁剪后的图片超过5 MiB，请缩小选区后重试");
        onConfirm(new File([blob], "cover.png", { type: "image/png" }));
      } finally {
        bitmap.close();
      }
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "裁剪失败，请重试");
    } finally {
      setSaving(false);
    }
  }

  return createPortal(
    <dialog ref={dialog} className="cover-crop-dialog" aria-labelledby="cover-crop-title" aria-describedby="cover-crop-help"
      onCancel={(event) => { event.preventDefault(); if (!saving) onCancel(); }}>
      <h2 id="cover-crop-title">裁剪封面</h2>
      <p id="cover-crop-help" className="muted">拖动图片选择区域，调整缩放。封面比例为2:3，也可用方向键移动。</p>
      <div className="cover-crop-workspace" role="group" aria-label="封面裁剪区域" tabIndex={0}
        aria-disabled={saving}
        onPointerDown={(event) => {
          if (saving || event.button !== 0 || drag.current) return;
          event.currentTarget.focus();
          event.currentTarget.setPointerCapture(event.pointerId);
          drag.current = { pointerId: event.pointerId, startX: event.clientX, startY: event.clientY, x, y };
        }}
        onPointerMove={(event) => {
          const start = drag.current;
          if (saving || !start || start.pointerId !== event.pointerId) return;
          const bounds = cropFrame.current!.getBoundingClientRect();
          setPosition({
            x: Math.max(-maxX, Math.min(maxX, start.x + (event.clientX - start.startX) / bounds.width * 2)),
            y: Math.max(-maxY, Math.min(maxY, start.y + (event.clientY - start.startY) / bounds.height * 3)),
          });
        }}
        onPointerUp={(event) => {
          if (drag.current?.pointerId !== event.pointerId) return;
          drag.current = null;
          event.currentTarget.releasePointerCapture(event.pointerId);
        }}
        onPointerCancel={() => { drag.current = null; }}
        onLostPointerCapture={() => { drag.current = null; }}
        onKeyDown={(event) => {
          if (saving || !["ArrowLeft", "ArrowRight", "ArrowUp", "ArrowDown"].includes(event.key)) return;
          event.preventDefault();
          const step = event.shiftKey ? 0.2 : 0.05;
          setPosition({
            x: Math.max(-maxX, Math.min(maxX, x + (event.key === "ArrowLeft" ? -step : event.key === "ArrowRight" ? step : 0))),
            y: Math.max(-maxY, Math.min(maxY, y + (event.key === "ArrowUp" ? -step : event.key === "ArrowDown" ? step : 0))),
          });
        }}>
        <div ref={cropFrame} className="cover-crop-stage">
          <div className="cover-crop-image" style={{ width: `${width / 2 * 100}%`, height: `${height / 3 * 100}%`, left: `${(1 + x) / 2 * 100}%`, top: `${(1.5 + y) / 3 * 100}%` }}>
            <BlobImage blob={source.file} alt="待裁剪的封面" />
          </div>
          <div className="cover-crop-grid" aria-hidden="true" />
        </div>
      </div>
      <label className="cover-crop-zoom">缩放
        <input type="range" min={1} max={3} step={0.01} value={zoom} disabled={saving}
          onChange={(event) => { setPosition({ x, y }); setZoom(Number(event.target.value)); }} />
      </label>
      {error && <p className="error" role="alert">{error}</p>}
      <div className="cover-crop-actions">
        <Button type="button" variant="outline" disabled={saving} onClick={onCancel}>取消裁剪</Button>
        <Button type="button" disabled={saving} onClick={() => void confirm()}>{saving ? "正在裁剪…" : "使用此封面"}</Button>
      </div>
    </dialog>, document.body,
  );
}
