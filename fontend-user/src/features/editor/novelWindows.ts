type NovelWindow = "chat" | "outline";

export function openNovelWindow(novelId: string, tool: NovelWindow) {
  const url = new URL(location.href);
  url.hash = `/novels/${encodeURIComponent(novelId)}/${tool}`;
  const desktop = url.searchParams.has("desktop");
  const key = tool === "outline" ? tool : url.hash;
  const existing = desktop ? undefined : browserWindows.get(key);
  if (existing && !existing.closed) {
    existing.focus();
    if (tool === "outline") {
      existing.dispatchEvent(new CustomEvent("ai-writing:open-outline", { detail: url.hash.slice(1) }));
    }
    return;
  }
  const opened = window.open(url, "_blank", "popup,width=960,height=760");
  if (opened && !desktop) browserWindows.set(key, opened);
}

const browserWindows = new Map<string, Window>();
