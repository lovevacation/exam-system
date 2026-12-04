/** 按管理节点和业务标签展示机构配置。 */
import React, { useEffect, useState } from "react";
import { Building2, History, LayoutTemplate, Network, Settings, Shield, Users } from "lucide-react";
import { id, query } from "./api";
import { Notice } from "./ui";
import { Audit } from "./management/Audit";
import { Levels } from "./management/Levels";
import { People } from "./management/People";
import { Roles } from "./management/Roles";
import { Templates } from "./management/Templates";
import { Spaces } from "./management/Spaces";
import { Selector } from "./management/forms";
import { pathName, within } from "./management/scope";

const sections = [
  { key: "levels", label: "组织架构", icon: Network },
  { key: "people", label: "人员", icon: Users },
  { key: "roles", label: "身份与权限", icon: Shield },
  { key: "spaces", label: "空间管理", icon: Building2 },
  { key: "templates", label: "推荐配置", icon: LayoutTemplate },
  { key: "audit", label: "审计与设置", icon: History },
];

export function OrganizationManagement({ org, call, contexts, updateContexts }) {
  const base = "/organizations/" + id(org.id);
  const [selectedContext, setContext] = useState("");
  const context = contexts.some((node) => node.id === selectedContext) ? selectedContext : contexts[0]?.id || "";
  const [tab, setTab] = useState("levels");
  const [view, setView] = useState(null);
  const [spacePage, setSpacePage] = useState({ items: [], nextCursor: "" });
  const [version, setVersion] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");

  useEffect(() => {
    const controller = new AbortController();
    setBusy(true);
    Promise.all([
      call(base, { signal: controller.signal }),
      call(base + "/spaces?limit=50", { signal: controller.signal }),
      call(base + "/management-nodes", { signal: controller.signal }),
    ]).then(([data, page, managed]) => {
      if (controller.signal.aborted) return;
      setView(data);
      setSpacePage(page);
      updateContexts(org.id, managed);
    }).catch((e) => {
      if (!controller.signal.aborted) setError(e.message);
    }).finally(() => { if (!controller.signal.aborted) setBusy(false); });
    return () => controller.abort();
  }, [base, call, org.id, updateContexts, version]);

  async function fetchMoreSpaces() {
    setBusy(true);
    setError("");
    try {
      const page = await call(base + "/spaces" + query({ limit: 50, after: spacePage.nextCursor }));
      setSpacePage({ items: [...spacePage.items, ...page.items], nextCursor: page.nextCursor });
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  }

  async function refresh(write) {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await write();
      setMessage("已保存。");
      setVersion((value) => value + 1);
    } catch (e) {
      setError(e.message);
      if (e.status === 409) setVersion((value) => value + 1);
      else setBusy(false);
    }
  }

  function write(method, path, body, confirmation) {
    if (confirmation && !window.confirm(confirmation)) return;
    return refresh(() => call(base + path, {
      method,
      body: { contextNodeId: context, ...body },
      ...(method === "POST" ? { headers: { "X-Policy-Revision": view.policyRevision } } : {}),
    }));
  }

  const index = new Map(view?.nodes.map((item) => [item.id, item]));
  const nodeText = (node) => pathName(node, index, " › ") || "已移除单位";
  const roleText = (role) => role ? role.name + " · " + nodeText(index.get(role.nodeId)) : "已移除身份";
  const nodes = view?.nodes.filter((item) => within(item.id, context, index)) || [];
  const roles = view?.roles.filter((item) => within(item.nodeId, context, index)) || [];
  const root = context === org.rootNodeId;
  const loadMore = spacePage.nextCursor && (
    <button className="secondary" disabled={busy} type="button" onClick={fetchMoreSpaces}>加载更多空间</button>
  );

  return (
    <div className="content management-content">
      <header className="page-heading">
        <div><h1><Settings size={25} /> 机构管理</h1><p>{org.name}</p></div>
        <Selector label="管理范围" items={contexts} text={view ? nodeText : undefined} value={context} onChange={setContext} />
      </header>
      <nav className="management-tabs" aria-label="机构管理页面">
        {sections.map(({ key, label, icon: Icon }) => (
          <button className={tab === key ? "primary" : "secondary"} key={key}
            aria-current={tab === key ? "page" : undefined} onClick={() => setTab(key)}>
            <Icon size={17} /> {label}
          </button>
        ))}
      </nav>
      <Notice error>{error}</Notice>
      <Notice>{message}</Notice>
      {view && !context && <Notice>当前账号暂无可管理的单位。</Notice>}
      {!view && busy && <p role="status">正在读取机构数据…</p>}
      {!view && error && <button className="secondary" onClick={() => { setError(""); setVersion(version + 1); }}>重试</button>}
      {view && context && <div key={context + ":" + tab}>
        {tab === "people" && <People {...{ view, nodes, nodeText, write, busy, root }} />}
        {tab === "levels" && <Levels {...{ view, nodes, nodeText, nodeIndex: index, context, contexts, setContext, write, busy }} />}
        {tab === "roles" && <><Roles {...{ view, nodes, nodeText, nodeIndex: index, roles, roleText, write, busy, call, base, spaces: spacePage.items.map(({ space }) => space) }} />{loadMore}</>}
        {tab === "spaces" && <Spaces {...{ spaces: spacePage.items, write, busy, root, call, base, refresh, loadMore }} />}
        {tab === "templates" && <Templates {...{ base, call, context, root, view, refresh, busy }} contextName={nodeText(index.get(context))} />}
        {tab === "audit" && <Audit key={`${base}/${context}/${view.policyRevision}`} {...{ view, context, base, call, busy, root, write }} />}
      </div>}
    </div>
  );
}
