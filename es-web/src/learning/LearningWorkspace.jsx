/** 管理自测会话及个人学习入口。 */
import React, { useState } from "react";
import { GraduationCap } from "lucide-react";
import { id } from "../api";
import { displayTime } from "../exam-organizer/model";
import { Notice, PageControls } from "../ui";
import { useCursorPage } from "../useCursorPage";
import { LearningRecord } from "./LearningRecord";
import { learningModes, learningStatus, scoreValid } from "./model";

function Records({ base, call, open }) {
  const page = useCursorPage(call, base + "/records");
  return <section className="platform-card">
    <h2>学习记录</h2>
    <ul className="space-records">{page.rows.map((record) => <li key={record.id}>
      <div><strong>{learningModes[record.mode]} · {record.sources.length} 题</strong>
        <small>{displayTime(record.startedAt)} · {learningStatus(record)}
          {record.total != null ? ` · ${record.total} / ${record.maximum} 分` : ""}</small></div>
      <button type="button" className="secondary" onClick={() => open({ id: record.id })}>
        {record.state === "ACTIVE" ? "继续作答" : "查看学习记录"}
      </button>
    </li>)}</ul>
    {!page.rows.length && !page.busy && !page.error && <p>暂无学习记录。</p>}
    <PageControls page={page} label="学习记录" />
  </section>;
}

function StartLearning({ base, call, go, canLearn, cart, setCart, practice, setPractice, open }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const picks = practice ? [practice] : cart;
  const kind = practice ? "单题练习" : "自测";

  async function start(event) {
    event.preventDefault();
    if (!picks.length || !canLearn) return;
    if (!picks.every((pick) => scoreValid(pick.maxScore))) {
      setError("每题满分须为 0 至 9999999999.99，最多两位小数。");
      return;
    }
    const items = picks.map(({ spaceId, refId, versionId, maxScore }) => ({ spaceId, refId, versionId, maxScore }));
    setBusy(true);
    setError("");
    try {
      const session = await call(base + (practice ? "/practice" : "/self-tests"), {
        method: "POST", body: practice ? items[0] : { items },
      });
      if (practice) setPractice(null);
      else setCart([]);
      open({ id: session.record.id, session });
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  function changeScore(pick, maxScore) {
    if (practice) setPractice({ ...pick, maxScore });
    else setCart((current) => current.map((item) => item.questionId === pick.questionId ? { ...item, maxScore } : item));
  }

  if (!canLearn) return <Notice>当前身份暂无开始练习或自测的权限。仍可查看本人学习记录。</Notice>;
  return <form className="platform-card question-fields" onSubmit={start}>
    <h2>{practice ? "准备单题练习" : `自测选题（${cart.length} / 50）`}</h2>
    <Notice error>{error}</Notice>
    {!picks.length && <p>从题库预览中选择版本，加入自测或直接练习。</p>}
    <ul className="space-records">{picks.map((item) => <li key={item.questionId}>
      <div><strong>{item.title}</strong><small>v{item.versionNo}</small></div>
      <label>题目满分<input type="text" inputMode="decimal" required disabled={busy}
        value={item.maxScore} onChange={(event) => changeScore(item, event.target.value)} /></label>
      {!practice && <button className="text-button" type="button" disabled={busy} onClick={() =>
        setCart((current) => current.filter((pick) => pick.questionId !== item.questionId))
      }>移除</button>}
    </li>)}</ul>
    <div className="platform-actions">
      {practice && <button type="button" className="secondary" disabled={busy} onClick={() => {
        setPractice(null);
        setError("");
      }}>取消练习选题</button>}
      <button type="button" className="secondary" disabled={busy} onClick={() => go("bank")}>去题库选题</button>
      {picks.length > 0 && <button className="primary" disabled={busy}>开始{kind}</button>}
    </div>
  </form>;
}

export function LearningWorkspace({ org, call, go, canLearn, cart, setCart, practice, setPractice, reportUnsaved }) {
  const base = "/organizations/" + id(org.id) + "/learning";
  const [opened, setOpened] = useState(null);
  const [notice, setNotice] = useState("");
  return <div className="content management-content">
    <header className="page-heading"><div><h1><GraduationCap size={25} /> 个人学习</h1><p>{org.name}</p></div></header>
    <Notice>{notice}</Notice>
    {opened ? <LearningRecord key={opened.id} recordId={opened.id} initial={opened.session} {...{ base, org, call, reportUnsaved }}
      back={(message) => { setOpened(null); setNotice(message || ""); }} /> : <div className="learning-layout">
      <StartLearning {...{ base, call, go, canLearn, cart, setCart, practice, setPractice }}
        open={(record) => { setNotice(""); setOpened(record); }} />
      <Records {...{ base, call }} open={(record) => { setNotice(""); setOpened(record); }} />
    </div>}
  </div>;
}
