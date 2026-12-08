import type { QueryClient } from "@tanstack/react-query";
import { request } from "../../shared/http";
import { novelKeys } from "./api";
import { characterKeys } from "./characterApi";

type ContentType = "volume" | "chapter" | "outline" | "character" | "conversation";
interface TrashEntry<Type> {
  type: Type;
  id: string;
  name: string;
  trashedAt: string;
}
export type TrashedNovel = TrashEntry<"novel">;
export type TrashedContent = TrashEntry<ContentType>;
export const trashKeys = {
  home: (userId: string) => ["trash", userId] as const,
  novel: (userId: string, novelId: string) => ["trash", userId, novelId] as const,
};
const homePath = "/api/novel/trash";
const novelPath = (novelId: string) => `/api/novel/novels/${encodeURIComponent(novelId)}/trash`;

export const listTrashedNovels = (signal: AbortSignal) => request<TrashedNovel[]>(homePath, { method: "GET", signal });
export const restoreNovel = (id: string) => request<void>(`${homePath}/novel/${encodeURIComponent(id)}/restore`, { method: "POST" });
export const listTrashedContent = (novelId: string, signal: AbortSignal) =>
  request<TrashedContent[]>(novelPath(novelId), { method: "GET", signal });
export const restoreContent = (novelId: string, items: TrashedContent[]) =>
  request<void>(`${novelPath(novelId)}/restore`, {
    method: "POST",
    data: { items: items.map(({ type, id }) => ({ type, id })) },
  });

const trashChannel = new BroadcastChannel("ai-writing-trash");
interface TrashChange { userId: string; novelId: string }

export async function refreshNovelContent(client: QueryClient, userId: string, novelId: string) {
  trashChannel.postMessage({ userId, novelId });
  await invalidateNovelContent(client, { userId, novelId });
}

export function listenForTrashChanges(client: QueryClient, currentUser: () => string | undefined) {
  const receive = (event: MessageEvent<TrashChange>) => {
    const change = event.data;
    if (change?.userId === currentUser() && typeof change?.novelId === "string") {
      void invalidateNovelContent(client, change);
    }
  };
  trashChannel.addEventListener("message", receive);
  return () => trashChannel.removeEventListener("message", receive);
}

async function invalidateNovelContent(client: QueryClient, { userId, novelId }: TrashChange) {
  await Promise.all([
    client.invalidateQueries({ queryKey: novelKeys.all(userId), exact: true }),
    client.invalidateQueries({ queryKey: novelKeys.detail(userId, novelId) }),
    client.invalidateQueries({ queryKey: trashKeys.home(userId), exact: true }),
    client.invalidateQueries({ queryKey: trashKeys.novel(userId, novelId) }),
    client.invalidateQueries({ queryKey: characterKeys.list(userId, novelId) }),
    ...["chapters", "volumes", "outlines", "chat"].map((key) => client.invalidateQueries({ queryKey: [key, userId, novelId] })),
  ]);
}
