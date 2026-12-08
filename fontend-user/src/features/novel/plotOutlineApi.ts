import { request } from "../../shared/http";
import { defaultEmbedding } from "../../shared/embedding";

export const plotOutlineTypes = ["NOVEL", "VOLUME", "CHAPTER"] as const;
export type PlotOutlineType = typeof plotOutlineTypes[number];

export interface CreatePlotOutline {
  type: PlotOutlineType;
  title: string;
  parentId: string | null;
}

export interface PlotOutline extends CreatePlotOutline {
  id: string;
  content: string;
  version: number;
}

const base = (novelId: string) => `/api/novel/novels/${encodeURIComponent(novelId)}/outlines`;
export const removePlotOutline = (novelId: string, id: string) =>
  request<void>(`${base(novelId)}/${encodeURIComponent(id)}`, { method: "DELETE" });
export const outlineKeys = { list: (userId: string, novelId: string) => ["outlines", userId, novelId] as const };

export const listPlotOutlines = (novelId: string, signal?: AbortSignal) =>
  request<PlotOutline[]>(base(novelId), { method: "GET", signal });

export const createPlotOutline = (novelId: string, data: CreatePlotOutline) =>
  request<PlotOutline>(base(novelId), { method: "POST", data: { ...data, embedding: defaultEmbedding } });

export const updatePlotOutline = (novelId: string, { id, title, content, version }: PlotOutline) =>
  request<PlotOutline>(`${base(novelId)}/${encodeURIComponent(id)}`, { method: "PUT", data: { title, content, version, embedding: defaultEmbedding } });
