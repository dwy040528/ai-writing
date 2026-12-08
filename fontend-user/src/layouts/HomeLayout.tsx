import { NavLink, Outlet, useLocation } from "react-router-dom";
import { useAuth } from "../features/auth";
import { Button } from "../shared/ui/button";

export function HomeLayout() {
  const user = useAuth((state) => state.user);
  const { pathname } = useLocation();
  return <div className="home-shell">
    <aside className="sidebar">
      <div className="brand"><span className="brand-mark small">文</span><strong>AI 写作</strong></div>
      <nav aria-label="主导航">
        <NavLink to="/bookshelf" className={({ isActive }) => isActive || pathname.startsWith("/novels/") ? "nav-item active" : "nav-item"}>书架</NavLink>
        <NavLink to="/trash" className={({ isActive }) => `nav-item${isActive ? " active" : ""}`}>回收站</NavLink>
        <NavLink to="/profile" className={({ isActive }) => `nav-item${isActive ? " active" : ""}`}>个人主页</NavLink>
      </nav>
      <div className="sidebar-account">
        <span title={user?.username}>{user?.username || user?.account}</span>
        <Button variant="outline" onClick={() => useAuth.getState().logout()}>退出登录</Button>
      </div>
    </aside>
    <main className="home-content"><Outlet /></main>
  </div>;
}
