import React, { useState } from "react";
import { ArrowLeft, ArrowRight, KeyRound, UserRound } from "lucide-react";
import { Brand, Notice } from "./ui";
import { request } from "./api";

export function Access({ connect, back }) {
  const [login, setLogin] = useState("");
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function perform(work) {
    setBusy(true);
    setError("");
    try {
      await work();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <main className="access-page">
      <div className="access-decoration">
        <Brand />
        <div>
          <h1>考务平台</h1>
          <p>登录后可以进入已绑定的机构或使用平台管理功能。</p>
        </div>
        <div aria-hidden="true" className="access-geometry">
          <i />
          <i />
          <i />
        </div>
      </div>
      <div className="access-main">
        <button className="text-button access-back" onClick={back} disabled={busy}>
          <ArrowLeft size={17} /> 返回平台
        </button>
        <section className="access-form">
          <span className="stat-icon blue">
            <KeyRound size={22} />
          </span>
          <h2>账号登录</h2>
          <p>使用平台分配的账号登录。</p>
          <form
            onSubmit={(e) => {
              e.preventDefault();
              perform(async () => {
                const ticket = await request("/auth/login", null, {
                  method: "POST",
                  body: { login, password },
                });
                await connect(ticket.accessToken);
              });
            }}
          >
            <label>
              登录名
              <div className="login-field">
                <UserRound size={17} />
                <input
                  value={login}
                  onChange={(e) => setLogin(e.target.value)}
                  autoComplete="username"
                  maxLength={200}
                  required
                  placeholder="输入登录名"
                />
              </div>
            </label>
            <label>
              密码
              <div className="login-field">
                <KeyRound size={17} />
                <input
                  type="password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  autoComplete="current-password"
                  required
                  placeholder="输入密码"
                />
              </div>
            </label>
            <Notice error>{error}</Notice>
            <button className="primary submit-login" disabled={busy}>
              {busy ? "正在登录…" : "登录"} <ArrowRight size={17} />
            </button>
          </form>
        </section>
      </div>
    </main>
  );
}
