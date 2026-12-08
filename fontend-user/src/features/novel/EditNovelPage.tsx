import { useQuery } from "@tanstack/react-query";
import { useParams } from "react-router-dom";
import { useAuth } from "../auth";
import { getNovel, novelKeys } from "./api";
import { CreateNovelForm } from "./CreateNovelForm";
import { Button } from "../../shared/ui/button";

export function EditNovelPage() {
  const { novelId = "" } = useParams();
  const userId = useAuth((state) => state.user?.userId ?? "");
  const query = useQuery({ queryKey: novelKeys.detail(userId, novelId), queryFn: ({ signal }) => getNovel(novelId, signal) });
  return <section className="new-novel-page"><header className="page-heading"><h1>修改小说资料</h1></header>
    {query.isPending ? <p role="status">正在加载小说…</p> : query.isError ? <><p className="error" role="alert">{query.error.message}</p><Button onClick={() => void query.refetch()}>重试</Button></> : <CreateNovelForm key={query.data.id} novel={query.data} />}
  </section>;
}
