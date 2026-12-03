/** 展示当前权益、公开机构资料及 VIP 管理。 */
import React, { useRef, useState } from "react";
import { id, query } from "./api";
import { displayTime } from "./exam-organizer/model";
import { Dialog, downloadFile, Notice, PageControls, QuestionBody } from "./ui";
import { useCursorPage } from "./useCursorPage";
import { useResource } from "./useResource";

const vipStatuses = { NONE: "未开通", SCHEDULED: "待生效", ACTIVE: "生效中", EXPIRED: "已到期", REVOKED: "已撤销" };
const tiers = { USER: "普通用户", VIP: "VIP" };

export function AccountEntitlements({ call }) {
  const resource = useResource(call, "/me/platform-entitlements");
  return <div className="platform-actions">
    {resource.data && <span className="type-pill">{tiers[resource.data.tier] || "游客"}</span>}
    <Notice error>{resource.error}</Notice>
  </div>;
}

export function VipManagement({ call }) {
  const [login, setLogin] = useState("");
  const [selected, setSelected] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const form = useRef(null);
  const vipPath = (account) => "/platform/accounts/" + id(account.id) + "/vip";

  async function run(action) {
    setBusy(true);
    setError("");
    setMessage("");
    try { await action(); }
    catch (failure) { setError(failure.message); }
    finally { setBusy(false); }
  }

  function lookup() {
    run(async () => {
      const account = await call("/platform/accounts" + query({ login: login.trim() }));
      setSelected({ account, vip: await call(vipPath(account)) });
      form.current?.reset();
    });
  }

  function grant(event) {
    event.preventDefault();
    const values = new FormData(event.currentTarget);
    const toUtc = (name) => new Date(values.get(name)).toISOString().slice(0, 19);
    update("PUT", { revision: selected.vip.revision, startsAt: toUtc("startsAt"), expiresAt: toUtc("expiresAt") });
  }

  function update(method, body) {
    const { account, vip } = selected;
    run(async () => {
      const target = vipPath(account);
      try {
        const updated = await call(method === "DELETE" ? target + query({ revision: vip.revision }) : target,
          { method, body });
        setSelected({ account, vip: updated });
        setMessage(method === "DELETE" ? "VIP 权益已撤销。" : "VIP 权益已保存。");
      } catch (failure) {
        // 并发修改时读取最新修订，表单保留管理员本次填写的时间。
        if (failure.status === 409) setSelected({ account, vip: await call(target) });
        throw failure;
      }
    });
  }

  return <section className="platform-card question-fields">
    <h2>账号 VIP 权益</h2>
    <Notice error>{error}</Notice><Notice>{message}</Notice>
    <label>目标账号登录名<input maxLength={200} value={login} disabled={busy} onChange={(event) => {
      setLogin(event.target.value);
      setSelected(null);
    }} /></label>
    <div><button className="secondary" type="button" disabled={busy || !login.trim()} onClick={lookup}>查询 VIP 权益</button></div>
    {selected && <>
      <p><strong>{selected.account.login}</strong> · {vipStatuses[selected.vip.status]}</p>
      {selected.vip.startsAt && <p>{displayTime(selected.vip.startsAt)} 至 {displayTime(selected.vip.expiresAt)}</p>}
      <form ref={form} className="question-fields" onSubmit={grant}>
        <div className="question-line">
          <label>生效时间<input name="startsAt" type="datetime-local" required disabled={busy} /></label>
          <label>到期时间<input name="expiresAt" type="datetime-local" required disabled={busy} /></label>
        </div>
        <div className="platform-actions">
          <button className="primary" disabled={busy}>保存 VIP 有效期</button>
          {["ACTIVE", "SCHEDULED"].includes(selected.vip.status) &&
            <button className="secondary" type="button" disabled={busy} onClick={() => update("DELETE")}>撤销 VIP</button>}
        </div>
      </form>
    </>}
  </section>;
}

function PublicQuestions({ call, organization, space, back }) {
  // 对外题库请求携带登录态，浏览人员无需切换到资料所属的机构。
  const path = "/public/organizations/" + id(organization.id) + "/spaces/" + id(space.id) + "/questions";
  const questions = useCursorPage(call, path);
  const [selected, setSelected] = useState(null);
  const [error, setError] = useState("");
  const detail = useResource(call, selected ? path + "/refs/" + id(selected.refId) : "");
  function attachment(file) {
    const target = path + "/refs/" + id(selected.refId) +
      "/versions/" + id(detail.data.versionId) + "/attachments/" + id(file);
    downloadFile(call, target).catch((failure) => setError(failure.message));
  }
  return <>
    <div className="platform-actions"><button className="secondary" onClick={back}>返回机构资料</button></div>
    <h3>{space.name}</h3>
    {space.description && <p>{space.description}</p>}
    {!questions.busy && !questions.error && !questions.rows.length && <p>此空间暂无公开题目。</p>}
    <ul className="space-records">{questions.rows.map((row) => <li key={row.refId}>
      <strong>{row.title}</strong>
      <button className="secondary" onClick={() => { setError(""); setSelected(row); }}>查看题目</button>
    </li>)}</ul>
    <PageControls page={questions} label="公开题目" />
    {selected && <Dialog title={selected.title} close={() => setSelected(null)}>
      <div className="dialog-content">
        <Notice error>{detail.error || error}</Notice>
        {detail.loading && <p role="status">正在读取题目…</p>}
        {detail.data && <QuestionBody content={detail.data.content} attachment={attachment} />}
      </div>
    </Dialog>}
  </>;
}

function PublicSpaces({ call, organization, back }) {
  const spaces = useCursorPage(call, "/public/organizations/" + id(organization.id) + "/spaces");
  const [space, setSpace] = useState(null);
  if (space) return <PublicQuestions {...{ call, organization, space }} back={() => setSpace(null)} />;
  return <>
    <div className="platform-actions"><button className="secondary" onClick={back}>返回机构列表</button></div>
    <h3>{organization.name}</h3>
    {!spaces.busy && !spaces.error && !spaces.rows.length && <p>该机构暂无可读的对外空间。</p>}
    <ul className="space-records">{spaces.rows.map(({ space: item }) => <li key={item.id}>
      <div><strong>{item.name}</strong>{item.description && <small>{item.description}</small>}</div>
      <button className="secondary" onClick={() => setSpace(item)}>查看空间题库</button>
    </li>)}</ul>
    <PageControls page={spaces} label="对外空间" />
  </>;
}

export function PublicOrganizationLibrary({ call }) {
  const [open, setOpen] = useState(false);
  const [organization, setOrganization] = useState(null);
  const organizations = useCursorPage(call, open ? "/public/organizations" : "");
  return <details className="platform-card question-fields" onToggle={(event) => setOpen(event.currentTarget.open)}>
    <summary>机构对外资料</summary>
    {open && (organization ? <PublicSpaces key={organization.id} {...{ call, organization }} back={() => setOrganization(null)} />
      : <>
        {!organizations.busy && !organizations.error && !organizations.rows.length && <p>暂无开放资料的机构。</p>}
        <ul className="space-records">{organizations.rows.map((item) => <li key={item.id}>
          <strong>{item.name}</strong>
          <button className="secondary" onClick={() => setOrganization(item)}>浏览资料</button>
        </li>)}</ul>
        <PageControls page={organizations} label="对外资料机构" />
      </>)}
  </details>;
}
