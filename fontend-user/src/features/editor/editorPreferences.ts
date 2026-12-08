import { useEffect, useState } from "react";

export const defaultPreferences = {
  indent: 2,
  blankLines: 0,
  fontSize: 16,
  lineHeight: 2,
  paragraphGap: 0,
  width: 860,
  clearSpaces: false,
  autoIndent: true,
  pairPunctuation: false,
  plainPaste: true,
  ignorePunctuation: false,
  ignoreWhitespace: true,
  openAtEnd: false,
};

export type EditorPreferences = typeof defaultPreferences;
export type EditorPreference = keyof EditorPreferences;

export const preferenceRanges = {
  indent: [0, 4],
  blankLines: [0, 2],
  fontSize: [12, 32],
  lineHeight: [1, 3],
  paragraphGap: [0, 48],
  width: [360, 1600],
} as const;

function readPreferences(value: string | null): EditorPreferences {
  try {
    const parsed = JSON.parse(value ?? "null");
    if (!parsed || typeof parsed !== "object") return defaultPreferences;
    return {
      indent: number("indent"),
      blankLines: number("blankLines"),
      fontSize: number("fontSize"),
      lineHeight: number("lineHeight"),
      paragraphGap: number("paragraphGap"),
      width: number("width"),
      clearSpaces: flag("clearSpaces"),
      autoIndent: flag("autoIndent"),
      pairPunctuation: flag("pairPunctuation"),
      plainPaste: flag("plainPaste"),
      ignorePunctuation: flag("ignorePunctuation"),
      ignoreWhitespace: flag("ignoreWhitespace"),
      openAtEnd: flag("openAtEnd"),
    };

    function number(key: keyof typeof preferenceRanges) {
      const candidate: unknown = parsed[key];
      const [min, max] = preferenceRanges[key];
      if (typeof candidate !== "number" || !Number.isFinite(candidate) || candidate < min || candidate > max) {
        return defaultPreferences[key];
      }
      return key === "lineHeight" ? candidate : Math.round(candidate);
    }

    function flag(key: { [K in EditorPreference]: EditorPreferences[K] extends boolean ? K : never }[EditorPreference]) {
      return typeof parsed[key] === "boolean" ? parsed[key] : defaultPreferences[key];
    }
  } catch {
    return defaultPreferences;
  }
}

/** 按用户保存本机编辑偏好，并同步同源窗口中的设置变化。 */
export function useEditorPreferences(userId: string) {
  const key = "ai-writing:editor-preferences:" + userId;
  const [preferences, setPreferences] = useState(() => {
    try { return readPreferences(localStorage.getItem(key)); }
    catch { return defaultPreferences; }
  });

  useEffect(() => {
    const onStorage = (event: StorageEvent) => {
      if (event.key === key || event.key === null) setPreferences(readPreferences(event.newValue));
    };
    window.addEventListener("storage", onStorage);
    return () => window.removeEventListener("storage", onStorage);
  }, [key]);

  function update(patch: Partial<EditorPreferences>) {
    const next = { ...preferences, ...patch };
    setPreferences(next);
    try { localStorage.setItem(key, JSON.stringify(next)); }
    catch { /* The current session can still use the settings when storage is unavailable. */ }
  }

  return { preferences, update, reset: () => update(defaultPreferences) };
}
