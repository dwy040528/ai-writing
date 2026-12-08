import { useRef, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Link, useNavigate } from "react-router-dom";
import { useAuth } from "../auth";
import { Button } from "../../shared/ui/button";
import { createNovel, updateNovel, novelKeys, type Novel } from "./api";
import { BlobImage, NovelCover } from "./NovelCover";
import { CoverCropDialog, type CoverSource } from "./CoverCropDialog";

export function CreateNovelForm({ novel }: { novel?: Novel }) {
  const coverInput = useRef<HTMLInputElement>(null);
  const [name, setName] = useState(novel?.name ?? "");
  const [genre, setGenre] = useState(novel?.genre ?? "");
  const [description, setDescription] = useState(novel?.description ?? "");
  const [cover, setCover] = useState<File | null>(null);
  const [removeCover, setRemoveCover] = useState(false);
  const hasCover = !!cover || !!novel?.coverUrl && !removeCover;
  const [coverError, setCoverError] = useState("");
  const [cropSource, setCropSource] = useState<CoverSource | null>(null);
  const [checking, setChecking] = useState(false);
  const userId = useAuth((state) => state.user?.userId ?? "");
  const client = useQueryClient();
  const navigate = useNavigate();
  const mutation = useMutation({
    mutationFn: () => novel ? updateNovel(novel.id, { name: name.trim(), genre: genre.trim(), description: description.trim(), removeCover }, cover) : createNovel({ name: name.trim(), genre: genre.trim(), description: description.trim() }, cover),
    onSuccess: (saved) => {
      if (useAuth.getState().user?.userId !== userId) return;
      void client.invalidateQueries({ queryKey: novelKeys.all(userId) });
      client.setQueryData(novelKeys.detail(userId, saved.id), saved);
      navigate(novel ? "/bookshelf" : `/novels/${saved.id}/edit`, { replace: true });
    },
  });
  const busy = mutation.isPending || checking || !!cropSource;
  async function selectCover(file: File | undefined) {
    if (!file) return;
    setChecking(true);
    setCoverError("");
    try {
      if (!["image/jpeg", "image/png"].includes(file.type) || file.size > 5 * 1024 * 1024 || !file.size)
        throw new Error("请选择不超过5 MiB的JPEG或PNG图片");
      const bitmap = await createImageBitmap(file).catch(() => { throw new Error("无法读取图片，请重新选择JPEG或PNG图片"); });
      const valid = bitmap.width <= 4096 && bitmap.height <= 4096;
      const source = { file, width: bitmap.width, height: bitmap.height };
      bitmap.close();
      if (!valid) throw new Error("封面宽高不能超过4096像素");
      setCropSource(source);
    } catch (error) {
      setCoverError(error instanceof Error ? error.message : "无法读取图片，请重新选择");
    } finally {
      setChecking(false);
    }
  }
  return <form className="novel-form" onSubmit={(event) => {
    event.preventDefault();
    if (!busy && name.trim() && genre.trim() && !coverError) mutation.mutate();
  }}>
    <fieldset disabled={busy}>
      <div className="novel-details">
        <label>作品名称 <span className="required">*</span><input required maxLength={25} value={name} onChange={(event) => setName(event.target.value)} placeholder="给你的故事起个名字" /></label>
        <label>作品类型 <span className="required">*</span><input required maxLength={15} value={genre} onChange={(event) => setGenre(event.target.value)} placeholder="例如：科幻、悬疑、仙侠" /></label>
        <label>作品简介 <span className="muted">选填</span><textarea maxLength={500} rows={4} value={description} onChange={(event) => setDescription(event.target.value)} placeholder="简单描述你的故事背景与核心设定…" /></label>
      </div>
      <div className="cover-field">
        <p className="cover-label">封面 <span className="muted">（选填）</span></p>
        <input
          ref={coverInput}
          hidden
          type="file"
          aria-label="封面文件"
          accept="image/jpeg,image/png"
          onChange={(event) => {
            void selectCover(event.target.files?.[0]);
            event.target.value = "";
          }}
        />
        <div className="cover-preview-wrap">
          <button
            type="button"
            className="cover-preview novel-cover"
            aria-label={hasCover ? "更换封面" : "选择封面"}
            aria-describedby="cover-help"
            onClick={() => coverInput.current?.click()}
          >
            {cover ? <BlobImage blob={cover} alt="封面预览" /> : novel?.coverUrl && !removeCover ? <NovelCover novel={{ ...novel, name }} /> : <span>{name.trim() || "你的书名"}</span>}
            <small className="cover-pick-hint">{checking ? "正在检查…" : hasCover ? "点击更换封面" : "点击选择封面"}</small>
          </button>
          {hasCover && <button type="button" className="cover-remove" aria-label="移除封面" title="移除封面"
            onClick={() => { setCover(null); setRemoveCover(true); setCoverError(""); }}>
            <svg width="16" height="16" viewBox="0 0 16 16" fill="none" stroke="currentColor"
              strokeWidth="1.5" strokeLinecap="round" aria-hidden="true" focusable="false">
              <path d="M3 3 13 13M13 3 3 13" />
            </svg>
          </button>}
        </div>
        <p id="cover-help" className="muted">JPEG / PNG，最多5 MiB，宽高不超过4096像素。不上传时使用默认封面。</p>
        {coverError && <p className="error" role="alert">{coverError} <button type="button" className="cover-error-dismiss" onClick={() => setCoverError("")}>关闭提示</button></p>}
      </div>
    </fieldset>
    {mutation.error && <p className="error" role="alert">{mutation.error.message}</p>}
    <div className="form-actions">
      <p className="muted">{novel ? "修改后将更新书架中的作品资料" : "创建后还可以随时修改作品信息"}</p>
      <div className="novel-form-buttons">
        {busy ? <Button type="button" variant="outline" disabled>取消</Button> : <Button asChild variant="outline"><Link to="/bookshelf">取消</Link></Button>}
        <Button type="submit" disabled={busy || !name.trim() || !genre.trim() || !!coverError}>
          {checking ? "正在检查封面…" : mutation.isPending ? (novel ? "正在保存…" : "正在创建…") : <>{novel ? "保存修改" : "创建作品"} <span aria-hidden="true">→</span></>}
        </Button>
      </div>
    </div>
    {cropSource && <CoverCropDialog source={cropSource}
      onCancel={() => setCropSource(null)}
      onConfirm={(file) => { setCover(file); setRemoveCover(false); setCropSource(null); }} />}
  </form>;
}
