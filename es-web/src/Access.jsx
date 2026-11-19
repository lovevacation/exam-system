import React, { useEffect, useState } from "react";
import {
  ArrowLeft,
  ArrowRight,
  Building2,
  KeyRound,
  LogOut,
  UserRound,
} from "lucide-react";
import { Brand, Notice } from "./ui";
import { query, request } from "./api";

export function Access({ token, connect, select, leave, back }) {
  const [login, setLogin] = useState("");
  const [password, setPassword] = useState("");
  const [organizations, setOrganizations] = useState([]);
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(!!token);
  const [error, setError] = useState("");
  useEffect(() => {
    if (!token) return;
    const controller = new AbortController();
    async function load() {
      setLoading(true);
      const all = [];
      let after = "";
      do {
        const list = await request(
          "/me/organizations" + query({ limit: 100, after }),
          token,
          { signal: controller.signal },
        );
        all.push(...list);
        after = list.length === 100 ? list.at(-1).id : "";
      } while (after);
      setOrganizations(all);
      setLoading(false);
    }
    load().catch((e) => {
      if (e.name !== "AbortError") {
        setError(e.message);
        setLoading(false);
      }
    });
    return () => controller.abort();
  }, [token]);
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
          <h1>机构工作区</h1>
          <p>使用平台分配的账号进入题库与考试。</p>
        </div>
        <div aria-hidden="true" className="access-geometry">
          <i />
          <i />
          <i />
        </div>
      </div>
      <div className="access-main">
        <button className="text-button access-back" onClick={back}>
          <ArrowLeft size={17} /> 返回工作台
        </button>
        <section className="access-form">
          {token ? (
            <>
              <span className="stat-icon blue">
                <Building2 size={22} />
              </span>
              <h2>选择机构</h2>
              <p>本次会话将使用所选机构的成员身份。</p>
              <Notice error>{error}</Notice>
              {loading && <p>正在读取机构…</p>}
              {!loading && !error && !organizations.length && (
                <Notice>
                  此账号暂无有效机构。请联系机构管理员核对成员绑定。
                </Notice>
              )}
              <div className="org-list">
                {organizations.map((org) => (
                  <button
                    key={org.id}
                    disabled={busy}
                    onClick={() => perform(() => select(org))}
                  >
                    <Building2 size={19} />
                    <span>{org.name}</span>
                    <ArrowRight size={18} />
                  </button>
                ))}
              </div>
              <button
                className="text-button"
                disabled={busy}
                onClick={() => perform(leave)}
              >
                <LogOut size={17} /> 退出登录
              </button>
            </>
          ) : (
            <>
              <span className="stat-icon blue">
                <KeyRound size={22} />
              </span>
              <h2>账号登录</h2>
              <p>登录后选择你要进入的机构。</p>
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  perform(async () => {
                    const ticket = await request("/auth/login", null, {
                      method: "POST",
                      body: { login, password },
                    });
                    setPassword("");
                    connect(ticket.accessToken);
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
            </>
          )}
        </section>
      </div>
    </main>
  );
}
