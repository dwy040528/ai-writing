import { useState, type ReactNode } from "react";
import { preferenceRanges, type EditorPreferences } from "./editorPreferences";

interface Props {
  open: boolean;
  onClose: () => void;
  preferences: EditorPreferences;
  onChange: (patch: Partial<EditorPreferences>) => void;
  onReset: () => void;
}

function Setting({ label, children }: { label: string; children: ReactNode }) {
  return <label className="editor-setting"><span>{label}</span>{children}</label>;
}

function NumberSetting({ label, value, min, max, step = 1, onChange }: {
  label: string; value: number; min: number; max: number; step?: number; onChange: (value: number) => void;
}) {
  const [draft, setDraft] = useState<string | null>(null);
  return <input className="editor-setting-number" type="number" aria-label={label} min={min} max={max} step={step}
    value={draft ?? value} onBlur={() => setDraft(null)} onChange={(event) => {
      setDraft(event.currentTarget.value);
      const number = event.currentTarget.valueAsNumber;
      if (Number.isFinite(number) && number >= min && number <= max) onChange(step === 1 ? Math.round(number) : number);
    }} />;
}

function PresetSetting({ label, value, values, range, unit, step, onChange }: {
  label: string; value: number; values: readonly number[]; range: readonly [number, number];
  unit: string; step: number; onChange: (value: number) => void;
}) {
  const [custom, setCustom] = useState(false);
  const showCustom = custom || !values.includes(value);
  return <div className="editor-setting-with-custom">
    <Setting label={label}>
      <select aria-label={label} value={showCustom ? "custom" : value} onChange={(event) => {
        const selected = event.currentTarget.value;
        setCustom(selected === "custom");
        if (selected !== "custom") onChange(Number(selected));
      }}>
        {values.map((choice) => <option key={choice} value={choice}>{choice}{unit}</option>)}
        <option value="custom">自定义</option>
      </select>
    </Setting>
    {showCustom && <label className="editor-setting-custom"><span>{unit}</span>
      <NumberSetting label={label + "自定义数值"} value={value} min={range[0]} max={range[1]} step={step} onChange={onChange} />
    </label>}
  </div>;
}

type Flag = { [K in keyof EditorPreferences]: EditorPreferences[K] extends boolean ? K : never }[keyof EditorPreferences];

export function EditorSettings({ open, onClose, preferences, onChange, onReset }: Props) {
  const [resetCount, setResetCount] = useState(0);
  const toggle = (label: string, key: Flag) => <Setting label={label}>
    <input className="editor-setting-switch" type="checkbox" role="switch"
      checked={preferences[key]} onChange={(event) => onChange({ [key]: event.currentTarget.checked })} />
  </Setting>;
  return <aside id="editor-settings-panel" className="editor-settings-panel" data-open={open} inert={!open}
    aria-hidden={!open} aria-labelledby="editor-settings-title"
    onKeyDown={(event) => { if (event.key === "Escape") { event.stopPropagation(); onClose(); } }}>
    <div className="editor-settings-inner">
      <header>
        <strong id="editor-settings-title">编辑器设置</strong>
        <button type="button" aria-label="关闭编辑器设置" onClick={onClose}>×</button>
      </header>
      <div className="editor-settings-scroll">
        <section aria-labelledby="editor-layout-settings">
          <h2 id="editor-layout-settings">排版设置</h2>
          <Setting label="段首缩进">
            <select aria-label="段首缩进" value={preferences.indent} onChange={(event) => onChange({ indent: Number(event.currentTarget.value) })}>
              <option value={0}>不缩进</option>
              {[1, 2, 3, 4].map((indent) => <option key={indent} value={indent}>{indent} 个字符</option>)}
            </select>
          </Setting>
          <Setting label="段间空行">
            <select aria-label="段间空行" value={preferences.blankLines} onChange={(event) => onChange({ blankLines: Number(event.currentTarget.value) })}>
              {["无空行", "空一行", "空两行"].map((label, index) => <option key={label} value={index}>{label}</option>)}
            </select>
          </Setting>
          <PresetSetting key={"line" + resetCount} label="行间距" unit=" 倍" value={preferences.lineHeight} values={[1.5, 1.75, 2, 2.5]}
            range={preferenceRanges.lineHeight} step={0.05} onChange={(lineHeight) => onChange({ lineHeight })} />
          <PresetSetting key={"gap" + resetCount} label="段落间距" unit=" px" value={preferences.paragraphGap} values={[0, 8, 16, 24]}
            range={preferenceRanges.paragraphGap} step={1} onChange={(paragraphGap) => onChange({ paragraphGap })} />
          {toggle("清除多余空格", "clearSpaces")}
          <Setting label="字号"><NumberSetting label="字号" value={preferences.fontSize} min={12} max={32} onChange={(fontSize) => onChange({ fontSize })} /></Setting>
          <Setting label="正文宽度"><NumberSetting label="正文宽度" value={preferences.width} min={360} max={1600} onChange={(width) => onChange({ width })} /></Setting>
        </section>
        <section aria-labelledby="editor-input-settings">
          <h2 id="editor-input-settings">输入设置</h2>
          {toggle("回车自动缩进", "autoIndent")}
          {toggle("成对标点", "pairPunctuation")}
          {toggle("纯文本粘贴", "plainPaste")}
        </section>
        <section aria-labelledby="editor-count-settings">
          <h2 id="editor-count-settings">字数设置</h2>
          {toggle("不计标点符号", "ignorePunctuation")}
          {toggle("不计空格及换行符", "ignoreWhitespace")}
        </section>
        <section aria-labelledby="editor-other-settings">
          <h2 id="editor-other-settings">其他设置</h2>
          {toggle("打开章节时定位至文末", "openAtEnd")}
          <button type="button" className="editor-settings-reset" onClick={() => { setResetCount((n) => n + 1); onReset(); }}>恢复默认设置</button>
        </section>
      </div>
    </div>
  </aside>;
}
