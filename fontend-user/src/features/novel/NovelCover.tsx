import { useEffect, useRef, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { useAuth } from "../auth";
import { getCover, type Novel } from "./api";

export function BlobImage({ blob, alt, onError }: { blob: Blob; alt: string; onError?: () => void }) {
  const ref = useRef<HTMLImageElement>(null);
  useEffect(() => {
    const url = URL.createObjectURL(blob);
    const image = ref.current!;
    image.src = url;
    return () => { image.removeAttribute("src"); URL.revokeObjectURL(url); };
  }, [blob]);
  return <img ref={ref} alt={alt} onError={onError} />;
}

export function NovelCover({ novel }: { novel: Novel }) {
  const userId = useAuth((state) => state.user?.userId ?? "");
  const query = useQuery({
    queryKey: ["novel-cover", userId, novel.coverUrl],
    queryFn: ({ signal }) => getCover(novel.coverUrl!, signal),
    enabled: !!novel.coverUrl,
    staleTime: Infinity,
  });
  const [failedBlob, setFailedBlob] = useState<Blob>();
  return <div className="novel-cover">
    {query.data && failedBlob !== query.data
      ? <BlobImage blob={query.data} alt={`${novel.name}封面`} onError={() => setFailedBlob(query.data)} />
      : <span>{novel.name}</span>}
  </div>;
}
