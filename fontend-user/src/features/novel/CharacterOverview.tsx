import { useState } from "react";
import type { UseQueryResult } from "@tanstack/react-query";
import { Button } from "../../shared/ui/button";
import { characterRoles, type CharacterSummary } from "./characterApi";

export function CharacterOverview({ query, busy, onCreate, onSelect }: {
  query: UseQueryResult<CharacterSummary[]>;
  busy: boolean;
  onCreate: () => void;
  onSelect: (id: string) => void;
}) {
  const [name, setName] = useState("");
  const [role, setRole] = useState("");
  const search = name.trim().toLocaleLowerCase();
  const characters = query.data ?? [];
  const matches = characters.filter((character) => character.name.toLocaleLowerCase().includes(search) &&
    (!role || character.roleType === Number(role)));

  return <div className="character-view">
    <div className="character-content">
      {query.isPending ? <p role="status">正在加载人物…</p> : query.isError && !query.data ? <>
        <p className="error" role="alert">{query.error.message}</p>
        <Button variant="outline" onClick={() => void query.refetch()}>重试</Button>
      </> : characters.length === 0 ? <div className="character-empty">
        <p>暂无人物设定</p>
        <Button disabled={busy} onClick={onCreate}>新建人物</Button>
      </div> : <>
        <div className="character-toolbar">
          <label>姓名搜索<input type="search" maxLength={100} value={name} placeholder="搜索人物姓名" onChange={(event) => setName(event.currentTarget.value)} /></label>
          <label>角色分类<select value={role} onChange={(event) => setRole(event.currentTarget.value)}>
            <option value="">全部分类</option>
            {characterRoles.map(({ value, label }) => <option key={value} value={value}>{label}</option>)}
          </select></label>
          <Button disabled={busy} onClick={onCreate}>新建人物</Button>
        </div>
        {matches.length === 0 ? <p className="character-empty" role="status">暂无符合条件的人物</p> :
          <ul className="character-grid" aria-label="人物卡">
            {matches.map(({ id, name, roleType, gender, age, identity }) => <li key={id}>
              <button type="button" className="character-card" disabled={busy} onClick={() => onSelect(id)} aria-label={`打开人物卡：${name}`}>
                <div className="character-card-heading">
                  <span className="character-avatar" aria-hidden="true">{Array.from(name)[0]}</span>
                  <div><strong>{name}</strong><div className="character-role">{characterRoles[roleType]?.label ?? "未分类"}</div></div>
                </div>
                <dl>
                  <div><dt>性别</dt><dd>{gender || "未填写"}</dd></div>
                  <div><dt>年龄</dt><dd>{age || "未填写"}</dd></div>
                  <div><dt>身份</dt><dd>{identity || "未填写"}</dd></div>
                </dl>
              </button>
            </li>)}
          </ul>}
      </>}
    </div>
  </div>;
}
