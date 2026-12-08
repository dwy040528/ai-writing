import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { Navigate } from "react-router-dom";
import { getCurrentUser } from "../user";
import { login, register as registerAccount } from "./api";
import { Button } from "../../shared/ui/button";
import { useAuth } from "./store";

export function AuthPage() {
  const token = useAuth((state) => state.token);
  const user = useAuth((state) => state.user);
  const reason = useAuth((state) => state.reason);
  const [register, setRegister] = useState(false);
  const [account, setAccount] = useState("");
  const [password, setPassword] = useState("");
  const [username, setUsername] = useState("");
  const [notice, setNotice] = useState("");
  const mutation = useMutation({
    mutationFn: async () => {
      if (register) {
        await registerAccount({
          account: account.trim(),
          password,
          username: username.trim(),
        });
        setRegister(false);
        setPassword("");
        setNotice("注册成功，请登录");
        return;
      }
      const value = await login({
        account: account.trim(),
        password,
      });
      useAuth.getState().setToken(value);
      try {
        useAuth.getState().setUser(await getCurrentUser());
      } catch (error) {
        useAuth.getState().logout();
        throw error;
      }
    },
  });
  if (token && user) return <Navigate to="/bookshelf" replace />;
  return (
    <main className="auth-shell">
      <section className="auth-card">
        <div className="brand-mark">文</div>
        <p className="eyebrow">AI 写作</p>
        <h1>{register ? "创建你的账号" : "欢迎回来"}</h1>
        <p className="muted">
          {register
            ? "从一次对话，开始你的创作。"
            : "登录后，与 AI 一起探索灵感。"}
        </p>
        <form
          onSubmit={(event) => {
            event.preventDefault();
            setNotice("");
            mutation.mutate();
          }}
        >
          <label>
            账号
            <input
              autoComplete="username"
              required
              maxLength={15}
              value={account}
              onChange={(event) => setAccount(event.target.value)}
              placeholder="请输入账号"
              disabled={mutation.isPending}
            />
          </label>
          {register && (
            <label>
              用户名 <span className="muted">（选填）</span>
              <input
                autoComplete="nickname"
                maxLength={20}
                value={username}
                onChange={(event) => setUsername(event.target.value)}
                placeholder="如何称呼你"
                disabled={mutation.isPending}
              />
            </label>
          )}
          <label>
            密码
            <input
              type="password"
              autoComplete={register ? "new-password" : "current-password"}
              required
              maxLength={20}
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              placeholder="请输入密码"
              disabled={mutation.isPending}
            />
          </label>
          {mutation.error && (
            <p className="error" role="alert">
              {mutation.error.message}
            </p>
          )}
          {reason && !mutation.error && (
            <p className="error" role="alert">
              {reason}
            </p>
          )}
          {notice && <p role="status">{notice}</p>}
          <Button
            disabled={mutation.isPending || !account.trim() || !password.trim()}
            type="submit"
          >
            {mutation.isPending ? "正在处理…" : register ? "注册账号" : "登录"}
          </Button>
        </form>
        <p className="switch-auth">
          {register ? "已有账号？" : "还没有账号？"}{" "}
          <button
            disabled={mutation.isPending}
            onClick={() => {
              setRegister(!register);
              mutation.reset();
              setNotice("");
              setPassword("");
            }}
          >
            {register ? "返回登录" : "创建账号"}
          </button>
        </p>
      </section>
      <footer>让灵感，在对话中生长</footer>
    </main>
  );
}
