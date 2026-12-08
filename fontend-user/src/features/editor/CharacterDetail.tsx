import type { ReactNode } from "react";
import { Button } from "../../shared/ui/button";
import { characterRoles } from "../novel/characterApi";
import type { CharacterDraft } from "./characterDraft";

const basicFields = [
  { field: "gender", label: "性别", maxLength: 20 },
  { field: "age", label: "年龄", maxLength: 50 },
  { field: "identity", label: "身份", maxLength: 200 },
] as const;

const settings = [
  { field: "appearance", label: "外貌" },
  { field: "personality", label: "性格" },
  { field: "background", label: "背景" },
] as const;

export function CharacterDetail({ draft, readOnly, status, error, onEdit, onBack }: {
  draft: CharacterDraft;
  readOnly: boolean;
  status: ReactNode;
  error: ReactNode;
  onEdit: (changes: Partial<CharacterDraft>) => void;
  onBack: () => void;
}) {
  function editExtra(key: number, change: { label?: string; value?: string }) {
    onEdit({ extra: draft.extra.map((field) => field.key === key ? { ...field, ...change } : field) });
  }

  function moveExtra(index: number, direction: -1 | 1) {
    const extra = [...draft.extra];
    const [field] = extra.splice(index, 1);
    extra.splice(index + direction, 0, field);
    onEdit({ extra });
  }

  function addExtra() {
    const key = Math.max(-1, ...draft.extra.map((field) => field.key)) + 1;
    onEdit({ extra: [...draft.extra, { label: "", value: "", key }] });
  }

  return <div className="character-view">
    <div className="character-content character-detail">
      <div className="character-detail-heading">
        <h1>{draft.name.trim() || "未命名人物"}</h1>
        {status}
        <Button variant="outline" disabled={readOnly} onClick={onBack}>返回人物总览</Button>
      </div>
      {error}
      <section className="character-section" aria-labelledby="character-basics">
        <h2 id="character-basics">基础信息</h2>
        <div className="character-basics">
          <label>姓名<input maxLength={100} value={draft.name} readOnly={readOnly} onChange={(event) => onEdit({ name: event.currentTarget.value })} /></label>
          <label>角色分类<select value={draft.roleType} disabled={readOnly} onChange={(event) => {
            const role = characterRoles.find(({ value }) => String(value) === event.currentTarget.value);
            if (role) onEdit({ roleType: role.value });
          }}>
            {characterRoles.map(({ value, label }) => <option key={value} value={value}>{label}</option>)}
          </select></label>
          {basicFields.map(({ field, label, maxLength }) => <label key={field}>{label}
            <input maxLength={maxLength} value={draft[field] ?? ""} readOnly={readOnly} onChange={(event) => onEdit({ [field]: event.currentTarget.value || null })} />
          </label>)}
        </div>
      </section>
      <section className="character-section" aria-labelledby="character-settings">
        <h2 id="character-settings">人物设定</h2>
        {settings.map(({ field, label }) => <label key={field}>{label}
          <textarea rows={4} maxLength={16000} value={draft[field] ?? ""} readOnly={readOnly} onChange={(event) => onEdit({ [field]: event.currentTarget.value || null })} />
        </label>)}
      </section>
      <section className="character-section" aria-labelledby="character-extra">
        <div className="character-detail-heading">
          <h2 id="character-extra">扩展设定</h2>
          <Button variant="outline" disabled={readOnly || draft.extra.length >= 50} onClick={addExtra}>新增属性</Button>
        </div>
        {draft.extra.length > 0 && <ol className="character-extra-list">
          {draft.extra.map(({ key, label, value }, index) => <li key={key}>
            <div className="character-extra-heading">
              <label>属性名称<input value={label} maxLength={100} readOnly={readOnly} onChange={(event) => editExtra(key, { label: event.currentTarget.value })} /></label>
              <div className="character-extra-actions">
                <Button variant="outline" disabled={readOnly || index === 0} aria-label={`上移第 ${index + 1} 项`} title="上移" onClick={() => moveExtra(index, -1)}>↑</Button>
                <Button variant="outline" disabled={readOnly || index === draft.extra.length - 1} aria-label={`下移第 ${index + 1} 项`} title="下移" onClick={() => moveExtra(index, 1)}>↓</Button>
                <Button variant="outline" disabled={readOnly} aria-label={`删除第 ${index + 1} 项`} onClick={() => onEdit({ extra: draft.extra.filter((field) => field.key !== key) })}>删除</Button>
              </div>
            </div>
            <label>属性内容<textarea rows={2} value={value} maxLength={2000} readOnly={readOnly} onChange={(event) => editExtra(key, { value: event.currentTarget.value })} /></label>
          </li>)}
        </ol>}
      </section>
    </div>
  </div>;
}
