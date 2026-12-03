/** 组合平台资料、机构选择和平台管理视图。 */
import React, { useEffect, useState } from "react";
import { ArrowLeft, ArrowRight, Building2, Download, FolderOpen } from "lucide-react";
import { id, query, request } from "./api";
import { Brand, Notice } from "./ui";
import { PlatformAudit } from "./management/PlatformAudit";
import { AccountEntitlements, PublicOrganizationLibrary, VipManagement } from "./PlatformEntitlements";

const PUBLIC = "/public/platform/resources";
const MANAGE = "/platform/resources";
const PAGE_SIZE = 20;

export function OrganizationPicker({ call, select, back }) {
  const [items, setItems] = useState([]);
  const [busy, setBusy] = useState(true);
  const [more, setMore] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    const controller = new AbortController();
    async function load() {
      try {
        const list = await call("/me/organizations" + query({ limit: PAGE_SIZE }), {
          signal: controller.signal,
        });
        if (controller.signal.aborted) return;
        setItems(list);
        setMore(list.length === PAGE_SIZE);
        if (list.length === 1) await select(list[0]);
      } catch (e) {
        if (!controller.signal.aborted) setError(e.message);
      } finally {
        if (!controller.signal.aborted) setBusy(false);
      }
    }
    load();
    return () => controller.abort();
  }, [call, select]);

  async function run(action) {
    setBusy(true);
    setError("");
    try {
      await action();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  }
  async function next() {
    const list = await call("/me/organizations" + query({ limit: PAGE_SIZE, after: items.at(-1).id }));
    setItems([...items, ...list]);
    setMore(list.length === PAGE_SIZE);
  }
  return (
    <main className="platform-main platform-picker">
      <button className="secondary" onClick={back} disabled={busy}>
        <ArrowLeft size={17} /> 返回平台
      </button>
      <h1>进入机构</h1>
      <Notice error>{error}</Notice>
      {busy && <p role="status">正在读取或进入机构…</p>}
      {!busy && !error && !items.length && <Notice>此账号暂无有效机构绑定。</Notice>}
      <div className="org-list">
        {items.map((org) => (
          <button key={org.id} disabled={busy} onClick={() => run(() => select(org))}>
            <Building2 size={19} /> <span>{org.name}</span> <ArrowRight size={18} />
          </button>
        ))}
      </div>
      {more && <button className="secondary" onClick={() => run(next)} disabled={busy}>加载更多</button>}
    </main>
  );
}

function ResourceList({ load, path, revision, manage, onChange }) {
  const [items, setItems] = useState([]);
  const [detail, setDetail] = useState(null);
  const [more, setMore] = useState(false);
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    const controller = new AbortController();
    setBusy(true);
    setError("");
    load(path + query({ limit: PAGE_SIZE }), { signal: controller.signal })
      .then((list) => {
        if (controller.signal.aborted) return;
        setItems(list);
        setMore(list.length === PAGE_SIZE);
      })
      .catch((e) => { if (!controller.signal.aborted) setError(e.message); })
      .finally(() => { if (!controller.signal.aborted) setBusy(false); });
    return () => controller.abort();
  }, [load, path, revision]);

  async function run(action) {
    setError("");
    setBusy(true);
    try {
      await action();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  }
  async function next() {
    const list = await load(path + query({ limit: PAGE_SIZE, after: items.at(-1).id }));
    setItems([...items, ...list]);
    setMore(list.length === PAGE_SIZE);
  }
  async function visibility(resource) {
    await load(MANAGE + "/" + id(resource.id) + "/visibility", {
      method: "PUT",
      body: { published: !resource.published },
    });
    onChange();
  }

  return (
    <section className="platform-list" aria-label={manage ? "管理资源" : "公开资源"}>
      <Notice error>{error}</Notice>
      {!busy && !error && !items.length && <Notice>{manage ? "暂无平台资源。" : "暂无公开资源。"}</Notice>}
      {busy && <p role="status">正在处理…</p>}
      {detail ? (
        <article className="platform-card">
          <button className="text-button" onClick={() => setDetail(null)}><ArrowLeft size={17} /> 返回资源列表</button>
          <h2>{detail.title}</h2>
          <p>{detail.description}</p>
          {detail.fileName && <a className="secondary" href={"/api" + PUBLIC + "/" + id(detail.id) + "/attachment"}><Download size={17} /> {detail.fileName}</a>}
        </article>
      ) : (
        <>
          {items.map((resource) => (
            <article className="platform-card" key={resource.id}>
              <h2>{resource.title}</h2>
              <p>{resource.description}</p>
              {manage ? (
                <div className="platform-actions">
                  <span>{resource.published ? "已公开" : "草稿"}</span>
                  <button className="secondary" disabled={busy} onClick={() => run(() => visibility(resource))}>
                    {resource.published ? "取消公开" : "公开发布"}
                  </button>
                </div>
              ) : (
                <button className="secondary" disabled={busy} onClick={() => run(async () => {
                  setDetail(await load(PUBLIC + "/" + id(resource.id)));
                })}>查看资源 <ArrowRight size={17} /></button>
              )}
            </article>
          ))}
          {more && <button className="secondary" disabled={busy} onClick={() => run(next)}>加载更多</button>}
        </>
      )}
    </section>
  );
}

const publicCall = request;

function PlatformManagement({ call, account }) {
  const [revision, setRevision] = useState(0);
  const [managerLogin, setManagerLogin] = useState("");
  const [manager, setManager] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const refresh = () => setRevision((value) => value + 1);

  async function run(action) {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await action();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  }

  function submit(action) {
    return (event) => {
      event.preventDefault();
      const form = event.currentTarget;
      const values = new FormData(form);
      return run(async () => {
        setMessage(await action(values));
        form.reset();
      });
    };
  }

  function chooseManager(target) {
    setManager(target);
    setManagerLogin(target.login);
  }

  function lookupManager() {
    return run(async () => {
      const target = await call("/platform/accounts" + query({ login: managerLogin }));
      chooseManager(target);
    });
  }

  const createResource = submit(async (values) => {
    const form = new FormData();
    const metadata = { title: values.get("title"), description: values.get("description") };
    form.set("metadata", new Blob([JSON.stringify(metadata)], { type: "application/json" }));
    const file = values.get("file");
    if (file.name) form.set("file", file);
    await call(MANAGE, { method: "POST", body: form });
    refresh();
    return "草稿已保存。";
  });

  const createAccount = submit(async (values) => {
    const login = values.get("login");
    const created = await call("/platform/accounts", {
      method: "POST",
      body: { login, password: values.get("password") },
    });
    chooseManager({ id: created.id, login });
    return "账号已创建，可将其设为机构首任管理员。";
  });

  const createOrganization = submit(async (values) => {
    if (!manager) return;
    await call("/platform/organizations", {
      method: "POST",
      body: { name: values.get("name"), accountId: manager.id },
    });
    return "机构已创建。";
  });

  return (
    <>
      <Notice error>{error}</Notice>
      <Notice>{message}</Notice>
      <div className="platform-forms">
        <form className="platform-card" onSubmit={createResource}>
          <h2>新建资源草稿</h2>
          <label>标题<input name="title" required maxLength={200} /></label>
          <label>正文<textarea name="description" required maxLength={4000} rows={4} /></label>
          <label>附件（选填，最大 1 MiB）<input name="file" type="file" /></label>
          <button className="primary" disabled={busy}>保存草稿</button>
        </form>
        <form className="platform-card" onSubmit={createAccount}>
          <h2>开通账号</h2>
          <label>登录名<input name="login" required maxLength={200} autoComplete="off" /></label>
          <label>初始密码<input name="password" type="password" required minLength={12} maxLength={72} autoComplete="new-password" /></label>
          <button className="primary" disabled={busy}>创建账号</button>
        </form>
        <form className="platform-card" onSubmit={createOrganization}>
          <h2>开通机构</h2>
          <label>机构名称<input name="name" required maxLength={200} /></label>
          <label>
            首任管理员登录名
            <input
              value={managerLogin}
              maxLength={200}
              disabled={busy}
              onChange={(event) => {
                setManagerLogin(event.target.value);
                setManager(null);
              }}
            />
          </label>
          <div className="platform-actions">
            <button className="secondary" type="button" disabled={busy || !managerLogin.trim()} onClick={lookupManager}>查找账号</button>
            <button className="text-button" type="button" disabled={busy} onClick={() => chooseManager({ id: account.accountId, login: account.login })}>使用当前账号</button>
          </div>
          {manager && <p role="status">已选择 <strong>{manager.login}</strong></p>}
          <button className="primary" disabled={busy || !manager}>创建机构</button>
        </form>
      </div>
      <VipManagement call={call} />
      <PlatformAudit call={call} />
      <ResourceList load={call} path={MANAGE} revision={revision} manage onChange={refresh} />
    </>
  );
}

export function Platform({ account, call, section, go, logout }) {
  const manage = section === "management" && account?.platformAdmin;
  const [error, setError] = useState("");
  const [leaving, setLeaving] = useState(false);
  async function leave() {
    setError("");
    setLeaving(true);
    try {
      await logout();
    } catch (e) {
      setError(e.message);
    } finally {
      setLeaving(false);
    }
  }
  return (
    <div className="platform-page">
      <header className="platform-header">
        <Brand />
        <nav className="platform-actions" aria-label="平台导航">
          {manage && <button className="secondary" onClick={() => go("platform")}>公开资源</button>}
          {account?.platformAdmin && !manage && <button className="secondary" onClick={() => go("management")}>平台管理</button>}
          {account ? (
            <>
              <button className="primary" onClick={() => go("organizations")}>进入机构</button>
              <button className="secondary" onClick={() => go("recover-binding")}>恢复人员绑定</button>
              <button className="secondary" disabled={leaving} onClick={leave}>退出登录</button>
            </>
          ) : <button className="primary" onClick={() => go("access")}>登录</button>}
        </nav>
      </header>
      <main className="platform-main">
        <Notice error>{error}</Notice>
        <div className="platform-title"><FolderOpen size={26} /><h1>{manage ? "平台管理" : "平台公开资源"}</h1></div>
        {account && <AccountEntitlements key={account.accountId} call={call} />}
        {manage ? <PlatformManagement call={call} account={account} /> : <>
          {account && <PublicOrganizationLibrary call={call} />}
          <ResourceList load={publicCall} path={PUBLIC} />
        </>}
      </main>
    </div>
  );
}
