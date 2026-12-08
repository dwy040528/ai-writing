import { request } from "../../shared/http";

export interface Novel {
  id: string;
  name: string;
  genre: string;
  description: string | null;
  coverUrl: string | null;
  totalWordCount: number;
  totalChapterCount: number;
  totalVolumeCount: number;
  createTime: string;
  updateTime: string | null;
}
export interface NovelMetadata {
  name: string;
  genre: string;
  description: string;
}
export const novelKeys = {
  all: (userId: string) => ["novels", userId] as const,
  detail: (userId: string, id: string) => ["novels", userId, id] as const,
};
export function listNovels(signal: AbortSignal) {
  return request<Novel[]>("/api/novel/novels", { method: "GET", signal });
}
export function getNovel(id: string, signal?: AbortSignal) {
  return request<Novel>(`/api/novel/novels/${encodeURIComponent(id)}`, { method: "GET", signal });
}
export function createNovel(metadata: NovelMetadata, cover: File | null) {
  const data = new FormData();
  data.append("metadata", new Blob([JSON.stringify(metadata)], { type: "application/json" }));
  if (cover) data.append("cover", cover);
  return request<Novel>("/api/novel/create", { method: "POST", data });
}
export function getCover(url: string, signal: AbortSignal) {
  return request(url, { method: "GET", responseType: "blob", signal });
}

export function updateNovel(id: string, metadata: NovelMetadata & { removeCover: boolean }, cover: File | null) {
  const data = new FormData();
  data.append("metadata", new Blob([JSON.stringify(metadata)], { type: "application/json" }));
  if (cover) data.append("cover", cover);
  return request<Novel>(`/api/novel/novels/${encodeURIComponent(id)}`, { method: "PUT", data });
}
export const removeNovel = (id: string) => request<void>(`/api/novel/novels/${encodeURIComponent(id)}`, { method: "DELETE" });
