import { request } from "../../shared/http";

export const characterRoles = [
  { value: 0, label: "未分类" },
  { value: 1, label: "主角" },
  { value: 2, label: "配角" },
  { value: 3, label: "其他" },
] as const;

export const characterRevisionConflict = 40906;

type CharacterRole = typeof characterRoles[number]["value"];

export interface CharacterSummary {
  id: string;
  name: string;
  roleType: CharacterRole;
  gender: string | null;
  age: string | null;
  identity: string | null;
}

export interface CharacterExtraField {
  label: string;
  value: string;
}

export interface CharacterFields extends Omit<CharacterSummary, "id"> {
  appearance: string | null;
  personality: string | null;
  background: string | null;
  extra: CharacterExtraField[];
}

export interface Character extends CharacterFields {
  id: string;
  revision: number;
}

export const characterKeys = { list: (userId: string, novelId: string) => ["characters", userId, novelId] as const };

const base = (novelId: string) => `/api/novel/novels/${encodeURIComponent(novelId)}/characters`;
const detail = (novelId: string, id: string) => `${base(novelId)}/${encodeURIComponent(id)}`;

export const listCharacters = (novelId: string, signal?: AbortSignal) =>
  request<CharacterSummary[]>(base(novelId), { method: "GET", signal });

export const getCharacter = (novelId: string, id: string) =>
  request<Character>(detail(novelId, id), { method: "GET" });

export const createCharacter = (novelId: string, name: string) =>
  request<Character>(base(novelId), { method: "POST", data: { name } });

export const updateCharacter = (novelId: string, id: string, revision: number, changes: Partial<CharacterFields>) =>
  request<Character>(detail(novelId, id), { method: "PUT", data: { ...changes, revision } });

export const sortCharacters = (novelId: string, characterIds: string[]) =>
  request<void>(`${base(novelId)}/sort`, { method: "PUT", data: { characterIds } });

export const removeCharacter = (novelId: string, id: string) =>
  request<void>(detail(novelId, id), { method: "DELETE" });
