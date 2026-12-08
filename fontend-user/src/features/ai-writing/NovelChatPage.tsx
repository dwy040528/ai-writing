import { useEffect, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { useParams } from "react-router-dom";
import { Button } from "../../shared/ui/button";
import { useAuth } from "../auth";
import { getNovel, novelKeys } from "../novel/api";
import { ChatPanel } from "./ChatPanel";
import { useChat } from "./store";

export function NovelChatPage() {
  const { novelId = "" } = useParams();
  return <NovelChatWindow key={novelId} novelId={novelId} />;
}

function NovelChatWindow({ novelId }: { novelId: string }) {
  const userId = useAuth((state) => state.user?.userId ?? "");
  const novel = useQuery({
    queryKey: novelKeys.detail(userId, novelId),
    queryFn: ({ signal }) => getNovel(novelId, signal),
  });
  if (novel.isPending) return <div className="workspace-state" role="status">正在加载小说…</div>;
  if (novel.isError) return <div className="workspace-state">
    <p className="error" role="alert">{novel.error.message}</p>
    <Button onClick={() => void novel.refetch()}>重试</Button>
  </div>;

  return <ActiveNovelChat novelId={novelId} novelName={novel.data.name} />;
}

function ActiveNovelChat({ novelId, novelName }: { novelId: string; novelName: string }) {
  const [scope] = useState(() => crypto.randomUUID());
  useEffect(() => {
    useChat.getState().enter(scope);
    return () => useChat.getState().leave(scope);
  }, [scope]);

  return <main className="novel-chat-window">
    <ChatPanel novelId={novelId} novelName={novelName} scope={scope} />
  </main>;
}
