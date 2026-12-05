/** 处理课堂小测的配置、答题与结果查看。 */
import React, { useEffect, useState } from "react";
import { ArrowRight, ClipboardCheck, Plus, RefreshCw } from "lucide-react";
import { id, instant } from "../api";
import { Dialog, Notice, PageControls } from "../ui";
import { useCursorPage } from "../useCursorPage";
import { useIdempotentPost } from "../useIdempotentPost";
import { coordinateLabel, displayTime, utcField } from "../exam-organizer/model";
import { MarkWrongButton } from "../learning/MarkWrongButton";
import { QuestionStrategyPicker, useQuestionStrategies } from "../useQuestionStrategies";
import { useResource } from "../useResource";
import { TaskCard, TaskSchedule, useTaskClock } from "./TaskCard";

export const quizBase = (org) => "/organizations/" + id(org.id) + "/layer-tasks/quizzes";

const states = {
  IN_PROGRESS: "作答中",
  SUBMITTED: "已交卷",
  AUTO_SUBMITTED: "已自动交卷",
};

function Runs({ attempts, maximum, review, now = Date.now() }) {
  return attempts.length ? (
    <ul className="space-records">
      {attempts.map((attempt) => {
        const settling = attempt.state === "IN_PROGRESS" && now >= instant(attempt.deadlineAt);
        return <li key={attempt.id}>
          <span>第 {attempt.number} 次 · {settling ? "结算中" : states[attempt.state]}</span>
          {attempt.score != null
            ? <strong>{attempt.score} / {maximum}</strong>
            : <small>截止 {displayTime(attempt.deadlineAt)}</small>}
          {review && attempt.score != null && attempt.score < maximum &&
            <button type="button" className="secondary" onClick={() => review(attempt)}>查看小测错题</button>}
        </li>;
      })}
    </ul>
  ) : <p>尚未开始作答。</p>;
}

function QuizMistakes({ org, call, quiz, attempt, close }) {
  const path = quizBase(org) + "/" + id(quiz.id) + "/attempts/" + id(attempt.id) + "/wrong-items";
  const resource = useResource(call, path);
  return <Dialog title={quiz.title + " · 小测错题"} close={close}>
    <div className="dialog-content question-fields">
      <Notice error>{resource.error}</Notice>
      {resource.loading && <p role="status">正在读取本次错题…</p>}
      {resource.data?.length === 0 && <p>本次没有错题。</p>}
      {resource.data?.length > 0 && <ul className="space-records">{resource.data.map(({ position, number }) =>
        <li key={position}><span>第 {number} 题</span>
          <MarkWrongButton call={call} org={org.id} source="QUIZ" activityId={quiz.id}
            attemptId={attempt.id} position={position} />
        </li>)}</ul>}
    </div>
  </Dialog>;
}

export function MyClassroomQuizzes({ org, call, open }) {
  const [review, setReview] = useState(null);
  const page = useCursorPage(call, quizBase(org) + "/mine");
  const now = useTaskClock(page.rows.flatMap((quiz) => [
    instant(quiz.opensAt), instant(quiz.closesAt), instant(quiz.attempts[0]?.deadlineAt),
  ]));
  return <section className="content">
    <header className="page-heading task-page-heading">
      <div><h1>我的课堂小测</h1><p>{org.name}</p></div>
      <button className="secondary" type="button" disabled={page.busy} onClick={page.refresh}>
        <RefreshCw size={16} aria-hidden="true" /> 刷新状态
      </button>
    </header>
    {!page.busy && !page.rows.length && !page.error && <div className="empty">
      <ClipboardCheck size={28} /><p>暂无分派的小测</p>
    </div>}
    <div className="task-list">{page.rows.map((quiz) => {
      const latest = quiz.attempts[0];
      const live = latest?.state === "IN_PROGRESS" && now < instant(latest.deadlineAt);
      const upcoming = now < instant(quiz.opensAt);
      const ended = now >= instant(quiz.closesAt);
      const remaining = quiz.maxAttempts - quiz.attempts.length;
      const canStart = !upcoming && !ended && (live || remaining > 0);
      const status = upcoming ? "待开始" : ended ? "已截止" : live ? "作答中"
        : remaining > 0 ? "可作答" : "次数已用完";
      const action = canStart && <button type="button" className="primary" onClick={() => open({
        ...quiz,
        attemptApi: {
          startPath: quizBase(org) + "/" + id(quiz.id) + "/attempts",
          // 续做恢复仍打开的答卷，重做用上一次答卷 ID 确认新尝试。
          startBody: { previousAttemptId: live ? null : latest?.id || null },
        },
      })}>{live ? "继续作答" : latest ? "再做一次" : "开始小测"} <ArrowRight size={17} /></button>;
      return <TaskCard key={quiz.id} title={quiz.title} Icon={ClipboardCheck} status={status}
        tone={canStart ? "live" : ended || remaining === 0 ? "done" : ""}
        action={action} footer={<span className="task-footnote">剩余 {remaining} / {quiz.maxAttempts} 次机会</span>}>
        <p className="task-meta">{quiz.questionCount} 题 · 每次 {quiz.durationMinutes} 分钟</p>
        <TaskSchedule start={quiz.opensAt} end={quiz.closesAt} />
        {quiz.attempts.length > 0 && <details className="task-history" open>
          <summary>作答记录（{quiz.attempts.length}）</summary>
          <Runs attempts={quiz.attempts} maximum={quiz.questionCount} now={now}
            review={ended ? (attempt) => setReview({ quiz, attempt }) : null} />
        </details>}
      </TaskCard>;
    })}</div>
    <PageControls page={page} label="课堂小测" />
    {review && <QuizMistakes {...{ org, call }} {...review} close={() => setReview(null)} />}
  </section>;
}

const quizDefaults = {
  title: "", snapshotId: "", opensAt: "", closesAt: "", durationMinutes: 10,
  questionCount: 5, maxAttempts: 2, redraw: false,
};
const quizLimits = [
  ["durationMinutes", "单次时长（分钟）", 1440],
  ["questionCount", "每人抽题数", 50],
  ["maxAttempts", "每人尝试次数", 10],
];

function QuizForm({ org, base, call, context, unitName, published, close, reportUnsaved }) {
  const [fields, setFields] = useState(quizDefaults);
  const [selected, setSelected] = useState([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const publishRequest = useIdempotentPost(call);
  const strategies = useQuestionStrategies(call, org.id, "quiz");
  const sources = useCursorPage(call, base + "/contexts/" + id(context) + "/snapshots");
  const coordinates = useCursorPage(call, base + "/contexts/" + id(context) + "/people-coordinates");
  const change = (key, value) => setFields((old) => ({ ...old, [key]: value }));
  const dirty = selected.length > 0 || (strategies.selected && strategies.selected !== strategies.options[0]?.id) || Object.entries(quizDefaults)
    .some(([key, value]) => String(fields[key]) !== String(value));

  // 表单内返回单独确认，工作台切页和浏览器离开复用全局未保存提示。
  useEffect(() => {
    reportUnsaved(dirty || busy);
    return () => reportUnsaved(false);
  }, [dirty, busy, reportUnsaved]);

  function leave() {
    if (!dirty || window.confirm("小测尚未发布，离开会丢失本次填写的内容。确定离开？")) close();
  }

  async function publish(event) {
    event.preventDefault();
    if (busy) return;
    setBusy(true);
    setError("");
    try {
      if (!fields.title.trim()) throw new Error("请输入小测名称。");
      if (!selected.length) throw new Error("请至少选择一组参加人员。");
      const opensAt = utcField(fields.opensAt);
      const closesAt = utcField(fields.closesAt);
      if (instant(closesAt) <= instant(opensAt)) throw new Error("关闭时间必须晚于开始时间。");
      const quiz = await publishRequest(base, {
        ...fields,
        title: fields.title.trim(),
        contextId: context,
        opensAt,
        closesAt,
        durationMinutes: Number(fields.durationMinutes),
        questionCount: Number(fields.questionCount),
        maxAttempts: Number(fields.maxAttempts),
        selectors: selected,
        selectionStrategy: strategies.selected,
      });
      published(quiz);
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  return <form className="quiz-form" onSubmit={publish}>
    <header className="quiz-form-header">
      <div><h2>布置课堂小测</h2><p>发布单位 · {unitName}</p></div>
      <button className="secondary" type="button" disabled={busy} onClick={leave}>返回列表</button>
    </header>
    <Notice error>{error}</Notice>
    <fieldset className="quiz-fields" disabled={busy}>
      <legend className="sr-only">小测设置</legend>
      <fieldset className="quiz-form-group">
        <legend>小测资料</legend>
        <label>小测名称<input required maxLength={200} value={fields.title}
          onChange={(e) => change("title", e.target.value)} /></label>
        <label>本人已保存的试卷快照<select required value={fields.snapshotId}
          onChange={(e) => change("snapshotId", e.target.value)}>
          <option value="">选择题目来源</option>
          {sources.rows.map((source) => <option key={source.id} value={source.id}>{source.title} · 快照 {source.snapshotNo}</option>)}
        </select></label>
        <PageControls page={sources} label="快照" />
        {!sources.busy && !sources.error && !sources.rows.length && <p>请先在组卷工作区保存试卷快照。</p>}
      </fieldset>
      <fieldset className="quiz-form-group">
        <legend>作答安排</legend>
        <div className="quiz-form-grid">
          <label>开始时间<input type="datetime-local" step="1" required value={fields.opensAt}
            onChange={(e) => change("opensAt", e.target.value)} /></label>
          <label>关闭时间<input type="datetime-local" step="1" required value={fields.closesAt}
            onChange={(e) => change("closesAt", e.target.value)} /></label>
        </div>
        <div className="quiz-form-grid quiz-number-grid">
          {quizLimits.map(([key, label, max]) => <label key={key}>{label}
            <input required type="number" min={1} max={max} value={fields[key]}
              onChange={(e) => change(key, e.target.value)} />
          </label>)}
        </div>
        <label className="quiz-checkbox"><input type="checkbox" checked={fields.redraw}
          onChange={(e) => change("redraw", e.target.checked)} />每次重做重新抽题</label>
        <QuestionStrategyPicker strategies={strategies} disabled={busy} />
        <p>从快照的单选、多选和判断题中选题，每题 1 分。</p>
      </fieldset>
      <fieldset className="quiz-form-group">
        <legend>参加人员（已选 {selected.length} 组）</legend>
        <p>可按发布单位及其下属单位的身份选择人员。</p>
        <div className="quiz-audience">{coordinates.rows.map((option) => {
          const checked = selected.some((row) => row.roleId === option.roleId);
          return <label key={option.roleId} className="exam-coordinate">
            <input type="checkbox" checked={checked} disabled={!checked && selected.length >= 100}
              onChange={(e) => setSelected((old) => e.target.checked
                ? [...old, { nodeId: option.nodeId, roleId: option.roleId }]
                : old.filter((row) => row.roleId !== option.roleId))} />
            {coordinateLabel(option)}
          </label>;
        })}</div>
        <PageControls page={coordinates} label="参加人员" />
        {!coordinates.busy && !coordinates.error && !coordinates.rows.length && <p>此发布单位暂无可选人员身份。</p>}
      </fieldset>
    </fieldset>
    <footer className="quiz-form-actions">
      <button className="primary" disabled={busy || !sources.rows.length || !coordinates.rows.length}>
        {busy ? "正在发布…" : "发布小测"}
      </button>
    </footer>
  </form>;
}

function QuizParticipants({ base, quiz, call, close }) {
  const page = useCursorPage(call, base + "/" + id(quiz.id) + "/participants");
  const [updates, setUpdates] = useState({});
  const [selected, setSelected] = useState(null);
  const [closesAt, setClosesAt] = useState("");
  const [reason, setReason] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  function extend(participant) {
    setSelected(participant);
    setClosesAt("");
    setReason("");
    setError("");
  }

  async function save(event) {
    event.preventDefault();
    if (busy) return;
    setBusy(true);
    setError("");
    try {
      const participant = await call(base + "/" + id(quiz.id) + "/participants/" +
        id(selected.memberId) + "/deadline", { method: "PUT", body: {
          revision: selected.revision, closesAt: utcField(closesAt), reason: reason.trim(),
        }});
      setUpdates((old) => ({ ...old, [participant.memberId]: participant }));
      setSelected(null);
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  return <section className="platform-card question-fields">
    <div className="question-section-heading"><h2>{quiz.title} · 完成情况</h2>
      <button className="secondary" onClick={close}>返回列表</button>
    </div>
    <Notice error>{page.error}</Notice>
    {selected && <form className="question-subcard question-fields" onSubmit={save}>
      <h3>延长 {selected.name} 的截止时间</h3>
      <Notice error>{error}</Notice>
      <label>新的关闭时间<input type="datetime-local" step="1" required value={closesAt}
        onChange={(e) => setClosesAt(e.target.value)} /></label>
      <label>原因<input required maxLength={2000} value={reason} onChange={(e) => setReason(e.target.value)} /></label>
      <div className="platform-actions"><button className="primary" disabled={busy}>确认延长</button>
        <button className="secondary" type="button" disabled={busy} onClick={() => setSelected(null)}>返回</button>
      </div>
    </form>}
    <ul className="space-records">{page.rows.map((row) => {
      const item = updates[row.memberId] || row;
      return <li key={item.memberId}><div><strong>{item.name}</strong>
        <p>关闭 {displayTime(item.closesAt)}</p>
        <Runs attempts={item.attempts} maximum={quiz.questionCount} />
      </div>
        {Date.now() < instant(item.closesAt) && <button className="secondary" onClick={() => extend(item)}>延长截止</button>}
      </li>;
    })}</ul>
    <PageControls page={page} label="小测分派" />
  </section>;
}

export function ClassroomQuizOrganizer({ org, call, quizContexts, reportUnsaved }) {
  const base = quizBase(org);
  const page = useCursorPage(call, base);
  const [contextId, setContextId] = useState("");
  const [forming, setForming] = useState(false);
  const [focused, setFocused] = useState(null);
  const context = quizContexts.find((c) => c.id === contextId) || quizContexts[0];

  return <section className="content">
    <header className="page-heading"><div><h1>小测管理</h1><p>{org.name}</p></div></header>
    {focused ? <QuizParticipants {...{ base, call }} quiz={focused} close={() => setFocused(null)} />
      : forming && context ? <QuizForm key={context.id} {...{ org, base, call, reportUnsaved }} context={context.id} unitName={context.path.join(" › ")}
        close={() => setForming(false)} published={(quiz) => {
          setForming(false);
          setFocused(quiz);
          page.refresh();
        }} /> : <>
        {context && <div className="platform-actions">
          <label>发布单位<select value={context.id} onChange={(e) => setContextId(e.target.value)}>
            {quizContexts.map((c) => <option key={c.id} value={c.id}>{c.path.join(" › ")}</option>)}
          </select></label>
          <button className="primary" onClick={() => setForming(true)}><Plus size={17} /> 布置课堂小测</button>
        </div>}
        <Notice error>{page.error}</Notice>
        {!page.busy && !page.rows.length && !page.error && <div className="empty">暂无已布置的小测</div>}
        <ul className="space-records">{page.rows.map((quiz) => <li key={quiz.id}>
          <div><strong>{quiz.title}</strong><small>关闭 {displayTime(quiz.closesAt)}</small></div>
          <button className="secondary" onClick={() => setFocused(quiz)}>完成情况</button>
        </li>)}</ul>
        <PageControls page={page} label="已布置小测" />
      </>}
  </section>;
}
