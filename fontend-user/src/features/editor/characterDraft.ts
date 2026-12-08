import type { Character, CharacterExtraField, CharacterFields } from "../novel/characterApi";

export interface CharacterDraft extends Omit<CharacterFields, "extra"> {
  extra: (CharacterExtraField & { key: number })[];
}

export interface CharacterEntry {
  kind: "character";
  id: string;
  saved: Character;
  draft: CharacterDraft;
}

export function characterEntry(saved: Character, previous?: CharacterDraft): CharacterEntry {
  const { id, name, gender, age, roleType, identity, appearance, personality, background, extra } = saved;
  const previousRows = previous?.extra.length === extra.length ? previous.extra : undefined;
  const rows = extra.map((field, index) => ({ ...field, key: previousRows?.[index].key ?? index }));
  return { kind: "character", id, saved, draft: { name, gender, age, roleType, identity, appearance, personality, background, extra: rows } };
}

export function characterChanges(base: CharacterFields, draft: CharacterDraft): Partial<CharacterDraft> {
  const changes: Partial<CharacterDraft> = {};
  const textFields = ["name", "gender", "age", "identity", "appearance", "personality", "background"] as const;
  for (const field of textFields) {
    if (base[field] !== draft[field]) Object.assign(changes, { [field]: draft[field] });
  }
  if (base.roleType !== draft.roleType) changes.roleType = draft.roleType;
  if (base.extra.length !== draft.extra.length || base.extra.some(({ label, value }, index) =>
    label !== draft.extra[index].label || value !== draft.extra[index].value)) changes.extra = draft.extra;
  return changes;
}

export function characterPatch(entry: CharacterEntry): Partial<CharacterFields> {
  const { extra, ...fields } = characterChanges(entry.saved, entry.draft);
  if (!entry.draft.name.trim()) throw new Error("人物姓名不能为空");
  if (extra?.some(({ label, value }) => !label.trim() || !value.trim())) {
    throw new Error("请填写每条扩展设定的名称和内容，或删除空白条目");
  }
  return extra ? { ...fields, extra: extra.map(({ label, value }) => ({ label, value })) } : fields;
}

export function acceptSavedCharacter(current: CharacterEntry, snapshot: CharacterEntry, saved: Character) {
  const next = characterEntry(saved, snapshot.draft);
  const newerEdits = characterChanges(snapshot.draft, current.draft);
  return { ...next, draft: { ...next.draft, ...newerEdits } };
}
