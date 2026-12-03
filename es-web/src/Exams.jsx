/** 管理正式考试入口、考生作答与成绩查看。 */
import React, { useEffect, useRef, useState } from "react";
import {
  ArrowLeft,
  ArrowRight,
  Bookmark,
  CheckCircle2,
  ClipboardCheck,
  RefreshCw,
  Save,
  Timer,
} from "lucide-react";
import { id, instant } from "./api";
import { useCursorPage } from "./useCursorPage";
import { TaskCard, TaskSchedule } from "./layer-tasks/TaskCard";
import { PersonalResult } from "./learning/PersonalResult";
import { demoExam, demoPaper, types } from "./data";
import { Dialog, downloadFile, Notice, PageControls, QuestionBody } from "./ui";

const outcomes = {
  SUBMITTED: "已交卷",
  AUTO_SUBMITTED: "已自动交卷",
  ABSENT: "缺考",
  CANCELLED: "已取消",
  INVALIDATED: "考试已标记无效",
  EXAM_INVALIDATED: "考试已标记无效",
};

function comparableAnswer(answer) {
  if (Array.isArray(answer)) return answer.map(comparableAnswer);
  if (answer === null || typeof answer !== "object") return answer;
  return Object.fromEntries(
    Object.keys(answer)
      .sort()
      .filter((key) => answer[key] != null)
      .map((key) => [key, comparableAnswer(answer[key])]),
  );
}

function temporaryFailure(failure) {
  return !failure.status || failure.status === 408 || failure.status >= 500;
}

export function Exams({ org, demo, call, open }) {
  const [selectedResult, setSelectedResult] = useState(null);
  const base = "/organizations/" + id(org.id) + "/exams/mine";
  const page = useCursorPage(call, demo ? "" : base);
  const exams = demo ? [demoExam] : page.rows;
  return (
    <section className="content">
      <header className="page-heading task-page-heading">
        <div><h1>我的考试</h1><p>{org.name}</p></div>
        {!demo && <button className="secondary" type="button" disabled={page.busy} onClick={page.refresh}>
          <RefreshCw size={16} aria-hidden="true" /> 刷新状态
        </button>}
      </header>
      <div className="task-list">
        {exams.map((exam) => {
          const upcoming = exam.phase === "UPCOMING";
          const ended = exam.phase === "ENDED";
          const state = outcomes[exam.state] || outcomes[exam.participation] ||
            (upcoming ? "未开始" : ended ? "已结束" : "可参加");
          const awaitingResult = exam.state === "PUBLISHED" && (ended || exam.participation === "SUBMITTED");
          const action = state === "可参加" ? (
            <button type="button" className="primary" onClick={() => open(exam)}>
              {exam.participation === "IN_PROGRESS" ? "继续作答" : "进入考试"} <ArrowRight size={17} />
            </button>
          ) : exam.resultAvailability === "AVAILABLE" ? (
            <button type="button" className="secondary" onClick={() => setSelectedResult(exam)}>查看成绩</button>
          ) : null;
          const resultStatus = awaitingResult && !action
            ? exam.resultAvailability === "PENDING" ? "成绩生成中" : "成绩尚未开放"
            : "";
          return <TaskCard key={exam.id} title={exam.title} Icon={ClipboardCheck} status={state}
            tone={state === "可参加" ? "live" : exam.participation === "SUBMITTED" ? "done" : ""}
            action={action} footer={resultStatus && <span className="task-footnote">{resultStatus}</span>}>
            <p className="task-meta">作答时长 {exam.durationMinutes} 分钟</p>
            <TaskSchedule start={exam.startAt} end={exam.endAt} />
          </TaskCard>;
        })}
      </div>
      {selectedResult && <PersonalResult exam={selectedResult} {...{ org, call }} close={() => setSelectedResult(null)} />}
      {!demo && <PageControls page={page} label="考试" />}
      {!demo && !page.busy && !page.error && !exams.length && (
        <div className="empty"><ClipboardCheck size={28} /><p>暂无考试安排</p></div>
      )}
    </section>
  );
}

export function Attempt({ org, demo, exam, call, back, attemptApi }) {
  const [paper, setPaper] = useState(null);
  const [position, setPosition] = useState(0);
  const [marked, setMarked] = useState(new Set());
  const [answers, setAnswers] = useState({});
  const [clock, setClock] = useState(Date.now());
  const [deadline, setDeadline] = useState(0);
  const [finalSaveAt, setFinalSaveAt] = useState(0);
  const [attemptRoute, setAttemptRoute] = useState("");
  const [loading, setLoading] = useState(false);
  const [saveState, setSaveState] = useState("已保存");
  const [error, setError] = useState("");
  const [closed, setClosed] = useState("");
  const [confirm, setConfirm] = useState(false);
  const [moving, setMoving] = useState(false);
  // 作答修订和待确认批次集中在同一引用，异步请求能使用最新状态。
  const editing = useRef({
    revision: 0,
    dirty: {},
    writing: null,
    sealed: false,
    pendingSave: null,
    submit: null,
    confirmedAnswers: {},
    lastSavedAt: 0,
    retryableSave: false,
  });
  const timer = useRef();
  const route = attemptRoute ||
    ("/organizations/" + id(org.id) + "/exams/" + id(exam.id) + "/attempt");
  const remaining = Math.max(0, Math.ceil((deadline - clock) / 1000));

  useEffect(() => {
    if (!paper || closed) return;
    const tick = setInterval(() => setClock(Date.now()), 1000);
    return () => clearInterval(tick);
  }, [paper, closed]);
  useEffect(() => () => clearTimeout(timer.current), []);
  useEffect(() => {
    if (!paper || closed) return;
    const guard = (event) => {
      if (
        Object.keys(editing.current.dirty).length ||
        editing.current.writing
      ) {
        event.preventDefault();
        event.returnValue = true;
      }
    };
    window.addEventListener("beforeunload", guard);
    return () => window.removeEventListener("beforeunload", guard);
  }, [paper, closed]);

  async function start() {
    setLoading(true);
    setError("");
    try {
      if (demo) {
        setDeadline(Date.now() + exam.durationMinutes * 60000);
        setClock(Date.now());
        setPaper(demoPaper);
        return;
      }
      const session = await call(attemptApi?.startPath || route + "/start", {
        method: "POST",
        body: attemptApi?.startBody,
      });
      const attempt = session.attempt;
      if (!attempt || attempt.state !== "IN_PROGRESS") {
        setClosed(
          outcomes[session.examState] || outcomes[attempt?.state || session.participation] || "考试已关闭",
        );
        return;
      }
      editing.current.revision = attempt.revision;
      editing.current.confirmedAnswers = attempt.answers || {};
      setAnswers(editing.current.confirmedAnswers);
      const clientNow = Date.now();
      const clockOffset = clientNow - instant(session.serverNow);
      setClock(clientNow);
      setDeadline(instant(attempt.deadlineAt) + clockOffset);
      setFinalSaveAt(session.finalSaveAt ? instant(session.finalSaveAt) + clockOffset : 0);
      const resolvedRoute = attemptApi ? attemptApi.startPath + "/" + id(attempt.id) : route;
      setAttemptRoute(resolvedRoute);
      setPaper(await call(resolvedRoute + "/paper"));
    } catch (e) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    if (!attemptApi || !paper || closed) return;
    const controller = new AbortController();
    let refreshing = false;
    async function refresh() {
      if (refreshing || editing.current.sealed || editing.current.submit) return;
      refreshing = true;
      try {
        const session = await call(route, { signal: controller.signal });
        if (controller.signal.aborted || editing.current.sealed || editing.current.submit) return;
        const attempt = session.attempt;
        if (attempt.state !== "IN_PROGRESS") {
          editing.current.sealed = true;
          setClosed(outcomes[attempt.state] || "作答已结束");
          return;
        }
        const clientNow = Date.now();
        setClock(clientNow);
        setDeadline(clientNow + instant(attempt.deadlineAt) - instant(session.serverNow));
      } catch {
        // 状态查询会重试，保存和交卷仍按各自的响应向考生确认。
      } finally {
        refreshing = false;
      }
    }
    const ticker = setInterval(refresh, 5000);
    return () => {
      clearInterval(ticker);
      controller.abort();
    };
  }, [attemptApi, paper, closed, call, route]);

  function write(submit = false, checkpoint = false) {
    const state = editing.current;
    if (state.writing) return state.writing;
    if (state.sealed || (!submit && state.submit)) return false;
    if (submit && !state.submit)
      state.submit = { revision: state.revision, answers: { ...state.dirty } };
    const retryingSave = !submit && Boolean(state.pendingSave);
    const changes = (submit ? state.submit : state.pendingSave) || {
      revision: state.revision,
      answers: { ...state.dirty },
    };
    if (!submit && !checkpoint && !Object.keys(changes.answers).length) return true;
    clearTimeout(timer.current);
    if (!submit) state.pendingSave = changes;
    setSaveState(submit ? "正在交卷…" : "正在保存…");
    setError("");
    state.writing = send(changes, submit, retryingSave);
    return state.writing;
  }

  async function saveReceipt(changes) {
    const { attempt } = await call(route);
    // 响应丢失时，只确认服务器确实已落下同一批答案的那次版本。
    if (
      attempt?.state !== "IN_PROGRESS" ||
      attempt.revision !== changes.revision + 1 ||
      !attempt.answersVisible
    ) return null;
    const saved = attempt.answers || {};
    const entries = Object.entries(changes.answers);
    const matches = entries.length ? entries.every(([key, value]) =>
      value === null
        ? !Object.hasOwn(saved, key)
        : JSON.stringify(comparableAnswer(saved[key])) === JSON.stringify(comparableAnswer(value)),
    ) : JSON.stringify(comparableAnswer(saved)) ===
        JSON.stringify(comparableAnswer(editing.current.confirmedAnswers));
    return matches ? { accepted: true, attempt } : null;
  }

  async function sendSubmission(changes) {
    const retryDelays = [250, 750];
    for (let retry = 0; ; retry += 1) {
      try {
        return await call(route + "/submit", {
          method: "POST",
          body: changes,
          signal: AbortSignal.timeout(10000),
        });
      } catch (failure) {
        if (!temporaryFailure(failure) || retry >= retryDelays.length) throw failure;
        await new Promise((resolve) => setTimeout(resolve, retryDelays[retry]));
      }
    }
  }

  async function send(changes, submit, retryingSave) {
    const state = editing.current;
    try {
      const res = await (demo
        ? { accepted: true, attempt: { revision: state.revision + 1 } }
        : submit ? sendSubmission(changes) : call(route + "/answers", {
            method: "PUT",
            body: changes,
            signal: AbortSignal.timeout(5000),
          }).catch(async (failure) => {
            if (retryingSave && failure.status === 409) {
              const receipt = await saveReceipt(changes);
              if (receipt) return receipt;
            }
            throw failure;
          }));
      if (!res.accepted || submit) {
        state.sealed = true;
        setConfirm(false);
        setClosed(
          res.accepted
            ? "交卷成功"
            : outcomes[res.code] || outcomes[res.attempt?.state] || "作答已截止",
        );
        return res.accepted;
      }
      state.revision = res.attempt.revision;
      state.pendingSave = null;
      state.confirmedAnswers = res.attempt.answers || state.confirmedAnswers;
      state.lastSavedAt = Date.now();
      state.retryableSave = false;
      for (const [key, value] of Object.entries(changes.answers))
        if (state.dirty[key] === value) delete state.dirty[key];
      setSaveState(Object.keys(state.dirty).length ? "待保存" : "已保存");
      if (Object.keys(state.dirty).length)
        timer.current = setTimeout(() => write(), 700);
      return true;
    } catch (e) {
      // 传输失败时保留原批次。用同一版本重试，确认后才发送更新的答案。
      if (!submit) {
        state.retryableSave = temporaryFailure(e);
        if (!state.retryableSave) state.pendingSave = null;
      }
      setSaveState(submit ? "交卷未确认" : "保存失败");
      setError(!submit && e.status === 409 ? e.message + " 当前页面的修改尚未保存。" : e.message);
      if (submit) setConfirm(false);
      return false;
    } finally {
      state.writing = null;
    }
  }

  useEffect(() => {
    if (!paper || !finalSaveAt || closed) return;
    const state = editing.current;
    let handle;
    let stopped = false;
    let running = false;
    let confirmed = false;
    const eligible = () =>
      !stopped && !state.sealed && !state.submit && Date.now() < deadline;

    async function checkpoint() {
      if (running || confirmed || !eligible()) return;
      running = true;
      try {
        if (state.writing && !(await state.writing) && !state.retryableSave) return;
        if (!eligible()) return;
        if (state.lastSavedAt >= finalSaveAt && !Object.keys(state.dirty).length) {
          confirmed = true;
          return;
        }
        // 先确认有歧义的旧批次，随后才能用新修订号保存当前答案。
        const hadPending = Boolean(state.pendingSave);
        confirmed = await write(false, true);
        if (confirmed && hadPending && eligible() && Object.keys(state.dirty).length)
          confirmed = await write(false, true);
        if (!confirmed && state.retryableSave && eligible())
          handle = setTimeout(checkpoint, 1000 + Math.random() * 700);
      } finally {
        running = false;
      }
    }

    function resume() {
      if (Date.now() < finalSaveAt || running || confirmed || !eligible()) return;
      clearTimeout(handle);
      checkpoint();
    }

    handle = setTimeout(checkpoint, Math.max(0, finalSaveAt - Date.now()));
    window.addEventListener("online", resume);
    document.addEventListener("visibilitychange", resume);
    return () => {
      stopped = true;
      clearTimeout(handle);
      window.removeEventListener("online", resume);
      document.removeEventListener("visibilitychange", resume);
    };
  }, [paper, finalSaveAt, deadline, closed]);

  // 所有换题入口等待当前保存回执，避免失败时离开带有未保存答案的题目。
  async function move(next) {
    const state = editing.current;
    if (next === position || moving || state.submit || state.sealed) return;
    setMoving(true);
    clearTimeout(timer.current);
    try {
      if (state.writing && !(await state.writing)) return;
      while (!state.sealed && Object.keys(state.dirty).length) {
        if (!(await write())) return;
      }
      if (!state.sealed) setPosition(next);
    } finally {
      setMoving(false);
    }
  }

  async function submitAttempt() {
    const state = editing.current;
    if (state.writing && !(await state.writing)) return;
    if (state.pendingSave && !(await write())) return;
    return write(true);
  }

  function edit(value) {
    const state = editing.current;
    if (!remaining || moving || state.submit || state.sealed) return;
    const key = paper.items[position].position;
    state.dirty[key] = value;
    setAnswers((previous) => {
      const latest = { ...previous };
      if (value === null) delete latest[key];
      else latest[key] = value;
      return latest;
    });
    clearTimeout(timer.current);
    setSaveState("待保存");
    timer.current = setTimeout(() => write(), 700);
  }

  function leave() {
    if (
      (Object.keys(editing.current.dirty).length || editing.current.writing) &&
      !editing.current.sealed &&
      !window.confirm("答卷有尚未确认保存的变更。确定返回？")
    )
      return;
    back();
  }

  const time = [
    Math.floor(remaining / 3600),
    Math.floor((remaining % 3600) / 60),
    remaining % 60,
  ]
    .map((x) => String(x).padStart(2, "0"))
    .join(":");
  if (closed || !paper)
    return (
      <div className="content">
        <button className="text-button" onClick={leave}>
          <ArrowLeft size={17} /> {attemptApi ? "返回我的小测" : "返回我的考试"}
        </button>
        <section className="start-card">
          <span className="stat-icon blue">
            {closed ? <CheckCircle2 size={25} /> : <ClipboardCheck size={25} />}
          </span>
          <h1>{closed || exam.title}</h1>
          <p>
            {closed
              ? exam.title
              : exam.durationMinutes + " 分钟 · 开始后由服务端记录截止时间"}
          </p>
          <Notice error>{error}</Notice>
          {!closed && (
            <button className="primary" disabled={loading} onClick={start}>
              {loading ? "正在进入…" : "开始作答"} <ArrowRight size={17} />
            </button>
          )}
        </section>
      </div>
    );
  const item = paper.items[position];
  const answered = Object.keys(answers).length;
  return (
    <div className="attempt">
      <div className="attempt-top">
        <button className="text-button" onClick={leave}>
          <ArrowLeft size={17} /> {attemptApi ? "返回小测" : "返回考试"}
        </button>
        <div className="attempt-title">
          <h1>{paper.title}</h1>
          <span>{saveState}</span>
        </div>
        <span className={"timer" + (remaining < 300 ? " timer-urgent" : "")}>
          <Timer size={18} />
          {time}
        </span>
      </div>
      <Notice error>{error}</Notice>
      {!remaining && (
        <Notice>作答时间已结束。{attemptApi ? "课堂小测" : "正式考试"}由服务端用已保存的答案结算。</Notice>
      )}
      <div className="attempt-layout">
        <section className="paper-card">
          <div className="paper-meta">
            <span className="type-pill">{types[item.content.type]}</span>
            <span>
              第 {position + 1} 题 / {paper.items.length} 题
            </span>
            <button
              className={
                "text-button mark" + (marked.has(position) ? " marked" : "")
              }
              onClick={() =>
                setMarked((old) => {
                  const updated = new Set(old);
                  if (updated.has(position)) updated.delete(position);
                  else updated.add(position);
                  return updated;
                })
              }
            >
              <Bookmark size={18} /> {marked.has(position) ? "已标记" : "标记"}
            </button>
          </div>
          <h2>{item.content.title}</h2>
          <QuestionBody
            content={item.content}
            answer={answers[item.position]}
            change={remaining && !moving && !editing.current.submit ? edit : undefined}
            attachment={
              demo
                ? undefined
                : (file) =>
                    downloadFile(
                      call,
                      route +
                        "/paper/items/" +
                        id(item.position) +
                        "/attachments/" +
                        id(file),
                    ).catch((e) => setError(e.message))
            }
          />
          <footer>
            <button
              className="secondary"
              disabled={!position || moving || Boolean(editing.current.submit)}
              onClick={() => move(position - 1)}
            >
              上一题
            </button>
            <button
              className="primary"
              disabled={position === paper.items.length - 1 || moving || Boolean(editing.current.submit)}
              onClick={() => move(position + 1)}
            >
              下一题 <ArrowRight size={17} />
            </button>
          </footer>
        </section>
        <aside className="answer-card">
          <h2>答题卡</h2>
          <p>
            已答 {answered} / {paper.items.length}
          </p>
          <div className="progress">
            <i style={{ width: (answered / paper.items.length) * 100 + "%" }} />
          </div>
          <div className="answer-grid">
            {paper.items.map((q, i) => (
              <button
                key={q.position}
                aria-label={"第 " + (i + 1) + " 题"}
                aria-current={i === position ? "step" : undefined}
                className={
                  (answers[q.position] ? "answered " : "") +
                  (i === position ? "current " : "") +
                  (marked.has(i) ? "flagged" : "")
                }
                disabled={moving || Boolean(editing.current.submit)}
                onClick={() => move(i)}
              >
                {i + 1}
              </button>
            ))}
          </div>
          <div className="answer-legend">
            <span>
              <i /> 未答
            </span>
            <span>
              <i /> 已答
            </span>
            <span>
              <i /> 标记
            </span>
          </div>
          <button
            className="secondary"
            onClick={() => write()}
            disabled={
              !remaining ||
              moving ||
              editing.current.writing ||
              !!editing.current.submit ||
              !Object.keys(editing.current.dirty).length
            }
          >
            <Save size={16} /> 保存作答
          </button>
          <button
            className="primary"
            onClick={() => setConfirm(true)}
            disabled={(!remaining && !editing.current.submit) || moving || Boolean(editing.current.writing)}
          >
            {editing.current.submit ? "重试交卷" : "交卷"}
          </button>
        </aside>
      </div>
      {confirm && (
        <Dialog
          title="确认交卷"
          close={() => !editing.current.writing && setConfirm(false)}
        >
          <div className="dialog-content">
            <p>
              已答 {answered} 题，剩余 {paper.items.length - answered}{" "}
              题未答。交卷后将结束本次作答。
            </p>
            <div className="dialog-actions">
              <button
                className="secondary"
                disabled={Boolean(editing.current.writing)}
                onClick={() => setConfirm(false)}
              >
                继续作答
              </button>
              <button
                className="primary"
                disabled={Boolean(editing.current.writing)}
                onClick={submitAttempt}
              >
                确认交卷
              </button>
            </div>
          </div>
        </Dialog>
      )}
    </div>
  );
}
