import { request } from "../../shared/http";

export interface ChapterParagraphLayout {
  index: number;
  indent?: "MANUAL_OFF" | "AUTO_OFF" | null;
  preserve?: boolean;
}
export interface ChapterLayout { softBreaks: number[]; paragraphs: ChapterParagraphLayout[] }
export interface Chapter { id: string; title: string; content: string; wordCount: number; revision: number; volumeId: string | null; layout?: ChapterLayout | null }
export interface Volume { id: string; name: string; chapterCount: number }
const base = (novelId: string) => `/api/novel/novels/${encodeURIComponent(novelId)}/chapters`;
const volumesBase = (novelId: string) => `/api/novel/novels/${encodeURIComponent(novelId)}/volumes`;
export const chapterKeys = { list: (userId: string, novelId: string) => ["chapters", userId, novelId] as const };
export const volumeKeys = { list: (userId: string, novelId: string) => ["volumes", userId, novelId] as const };
export const listChapters = (novelId: string, signal: AbortSignal) => request<Chapter[]>(base(novelId), { method: "GET", signal });
export const createChapter = (novelId: string, title: string, volumeId: string | null) => request<Chapter>(base(novelId), { method: "POST", data: { title, volumeId } });
export const listVolumes = (novelId: string, signal: AbortSignal) => request<Volume[]>(volumesBase(novelId), { method: "GET", signal });
export const createVolume = (novelId: string, name: string) => request<Volume>(volumesBase(novelId), { method: "POST", data: { name } });
export const removeVolume = (novelId: string, volumeId: string) => request<void>(`${volumesBase(novelId)}/${encodeURIComponent(volumeId)}`, { method: "DELETE" });
export const updateChapter = (novelId: string, chapter: Chapter) => request<Chapter>(`${base(novelId)}/${encodeURIComponent(chapter.id)}`, {
  method: "PUT", data: { title: chapter.title, content: chapter.content, revision: chapter.revision, ...(chapter.layout ? { layout: chapter.layout } : {}) },
});

export const removeChapter = (novelId: string, chapterId: string) => request<void>(`${base(novelId)}/${encodeURIComponent(chapterId)}`, { method: "DELETE" });
