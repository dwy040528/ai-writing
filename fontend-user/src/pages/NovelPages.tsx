import { CreateNovelForm } from "../features/novel/CreateNovelForm";
import { Bookshelf } from "../features/novel/Bookshelf";
export function BookshelfPage() { return <Bookshelf />; }

export function NewNovelPage() {
  return <section className="new-novel-page">
    <header className="page-heading"><h1>新建小说</h1><p className="muted">填写小说资料，开启新的创作。</p></header>
    <CreateNovelForm />
  </section>;
}

export function PlaceholderPage({ title }: { title: string }) {
  return <><header className="page-heading"><h1>{title}</h1></header><div className="page-state"><p className="muted">{title}功能开发中</p></div></>;
}
