/** 管理自测会话及个人学习入口。 */
import React, { useState } from "react";
import { GraduationCap } from "lucide-react";
import { id } from "../api";
import { displayTime, utcField } from "../exam-organizer/model";
import { Notice, PageControls } from "../ui";
import { useCursorPage } from "../useCursorPage";
import { QuestionStrategyPicker, useQuestionStrategies } from "../useQuestionStrategies";
import { initialTestSettings, LearningTests, TestSettings } from "./LearningTests";
import { LearningRecord } from "./LearningRecord";
import { notebookPath } from "./MarkWrongButton";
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

function NotebookCandidates({ org, call, selected, setSelected }) {
  const page = useCursorPage(call, notebookPath(org.id));
  const checked = new Set(selected);
  const sources = { LEARNING: "个人练习 / 自测", EXAM: "正式考试", QUIZ: "课堂小测" };

  return <fieldset className="question-subcard question-fields">
    <legend>错题候选（已选 {selected.length} / 50）</legend>
    {!page.busy && !page.error && !page.rows.length && <p>还没有标记的错题。</p>}
    <ul className="space-records">{page.rows.map((record) => <li key={record.id}>
      <label><input type="checkbox" checked={checked.has(record.id)}
        disabled={!checked.has(record.id) && selected.length >= 50}
        onChange={(event) => setSelected(event.target.checked
          ? [...selected, record.id] : selected.filter((id) => id !== record.id))} />
        {sources[record.source]} · 题位 {record.position} · {displayTime(record.createdAt)}
        {record.note && " · " + record.note}
      </label>
    </li>)}</ul>
    <PageControls page={page} label="错题候选" />
  </fieldset>;
}

function StartLearning({ org, base, call, go, canLearn, cart, setCart, practice, setPractice, open, savedPlan }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const picks = practice ? [practice] : cart;
  const kind = practice ? "单题练习" : "自测";
  const strategies = useQuestionStrategies(call, canLearn && !practice ? org.id : null, "learning");
  const [wrongIds, setWrongIds] = useState([]);
  const [planning, setPlanning] = useState(false);
  const [settings, setSettings] = useState(initialTestSettings);
  const [questionCount, setQuestionCount] = useState("10");
  const [wrongPercent, setWrongPercent] = useState("50");
  const pool = practice ? "MANUAL" : strategies.option?.pool || "MANUAL";
  const useManual = pool !== "WRONG_QUESTIONS";
  const useWrong = pool !== "MANUAL";
  const mixed = pool === "MIXED";
  const mayStart = (useManual && picks.length > 0) || (useWrong && wrongIds.length > 0);
  const targetWrong = Math.floor((Number(questionCount) * Number(wrongPercent) + 50) / 100);

  async function start(event) {
    event.preventDefault();
    if (!mayStart || !canLearn) return;
    if (useManual && !picks.every((pick) => scoreValid(pick.maxScore))) {
      setError("每题满分须为 0 至 9999999999.99，最多两位小数。");
      return;
    }
    const items = (useManual ? picks : []).map(({ spaceId, refId, versionId, maxScore }) =>
      ({ spaceId, refId, versionId, maxScore }));
    setBusy(true);
    setError("");
    try {
      const selection = {
        items, selectionStrategy: strategies.selected,
        wrongQuestionIds: useWrong ? wrongIds : undefined,
        questionCount: mixed ? Number(questionCount) : undefined,
        wrongPercent: mixed ? Number(wrongPercent) : undefined,
      };
      if (!practice && planning) {
        const window = settings.timing === "WINDOW" || settings.timing === "WINDOW_AND_LIMIT";
        const timed = settings.timing === "FROM_START" || settings.timing === "WINDOW_AND_LIMIT";
        const plan = await call(base + "/test-plans", { method: "POST", body: {
          title: settings.title.trim(), selection,
          settings: {
            timing: settings.timing,
            opensAt: window ? utcField(settings.opensAt) : undefined,
            closesAt: window ? utcField(settings.closesAt) : undefined,
            durationSeconds: timed ? Number(settings.minutes) * 60 : undefined,
            maxAttempts: Number(settings.attempts), redraw: settings.redraw,
            feedback: window ? settings.feedback : "IMMEDIATE",
          },
        } });
        setPlanning(false);
        setSettings(initialTestSettings);
        savedPlan(plan.title);
        return;
      }
      const session = await call(base + (practice ? "/practice" : "/self-tests"), {
        method: "POST", body: practice ? items[0] : selection,
      });
      if (practice) setPractice(null);
      else if (useManual) setCart([]);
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
    <h2>{practice ? "准备单题练习" : "自测选题"}</h2>
    <Notice error>{error}</Notice>
    <QuestionStrategyPicker strategies={strategies} disabled={busy} />
    {mixed && <div className="question-line">
      <label>自测题数<input type="number" min={1} max={50} required value={questionCount}
        disabled={busy} onChange={(event) => setQuestionCount(event.target.value)} /></label>
      <label>错题占比（%）<input type="number" min={0} max={100} required value={wrongPercent}
        disabled={busy} onChange={(event) => setWrongPercent(event.target.value)} /></label>
    </div>}
    {mixed && questionCount && wrongPercent && <p>
      计划抽取 {targetWrong} 道错题和 {Number(questionCount) - targetWrong} 道自选题。
    </p>}
    {useWrong && <NotebookCandidates {...{ org, call }} selected={wrongIds} setSelected={setWrongIds} />}
    {useManual && <fieldset className="question-subcard question-fields" disabled={busy}>
      <legend>{practice ? "已选练习题" : `自选候选（${picks.length} / 50）`}</legend>
      {!picks.length && <p>从题库预览中选择版本并加入自测。</p>}
      <ul className="space-records">{picks.map((item) => <li key={item.questionId}>
      <div><strong>{item.title}</strong><small>v{item.versionNo}</small></div>
      <label>题目满分<input type="text" inputMode="decimal" required disabled={busy}
        value={item.maxScore} onChange={(event) => changeScore(item, event.target.value)} /></label>
      {!practice && <button className="text-button" type="button" disabled={busy} onClick={() =>
        setCart((current) => current.filter((pick) => pick.questionId !== item.questionId))
      }>移除</button>}
    </li>)}</ul>
    </fieldset>}
    {!practice && <label><input type="checkbox" checked={planning} disabled={busy}
      onChange={(e) => setPlanning(e.target.checked)} /> 保存为可重复启动的自测计划</label>}
    {!practice && planning && <TestSettings value={settings} onChange={setSettings} busy={busy} />}
    <div className="platform-actions">
      {practice && <button type="button" className="secondary" disabled={busy} onClick={() => {
        setPractice(null);
        setError("");
      }}>取消练习选题</button>}
      {useManual && <button type="button" className="secondary" disabled={busy} onClick={() => go("bank")}>去题库选题</button>}
      {mayStart && <button className="primary" disabled={busy}>{!practice && planning ? "保存自测计划" : "开始" + kind}</button>}
    </div>
  </form>;
}

export function LearningWorkspace({ org, call, go, canLearn, cart, setCart, practice, setPractice, reportUnsaved }) {
  const base = "/organizations/" + id(org.id) + "/learning";
  const [opened, setOpened] = useState(null);
  const [notice, setNotice] = useState("");
  const [planCreated, setPlanCreated] = useState("");
  const [planRefresh, setPlanRefresh] = useState(0);
  const open = (record) => { setNotice(""); setOpened(record); };
  return <div className="content management-content">
    <header className="page-heading"><div><h1><GraduationCap size={25} /> 个人学习</h1><p>{org.name}</p></div></header>
    <Notice>{notice}</Notice>
    {opened ? <LearningRecord key={opened.id} recordId={opened.id} initial={opened.session} {...{ base, org, call, reportUnsaved }}
      back={(message) => { setOpened(null); setNotice(message || ""); }} /> : <div className="learning-layout">
      <StartLearning {...{ org, base, call, go, canLearn, cart, setCart, practice, setPractice, open }}
        savedPlan={(title) => {
          setPlanCreated("已保存「" + title + "」。");
          setPlanRefresh((value) => value + 1);
        }} />
      <div className="question-fields">
        <LearningTests {...{ base, call, canLearn, open, planCreated }} refresh={planRefresh} />
        <Records {...{ base, call, open }} />
      </div>
    </div>}
  </div>;
}
