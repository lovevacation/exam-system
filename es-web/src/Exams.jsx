import React, { useEffect, useRef, useState } from "react";
import {
  ArrowLeft,
  ArrowRight,
  Bookmark,
  CheckCircle2,
  ClipboardCheck,
  Clock3,
  Save,
  Timer,
} from "lucide-react";
import { id, instant, query } from "./api";
import { PersonalResult } from "./learning/PersonalResult";
import { demoExam, demoPaper, types } from "./data";
import { Dialog, downloadFile, Notice, QuestionBody } from "./ui";

const outcomes = {
  SUBMITTED: "已交卷",
  AUTO_SUBMITTED: "已自动交卷",
  ABSENT: "缺考",
  CANCELLED: "已取消",
};

export function Exams({ org, demo, call, open }) {
  const [selectedResult, setSelectedResult] = useState(null);
  const [exams, setExams] = useState(demo ? [demoExam] : []);
  const [cursor, setCursor] = useState("");
  const [next, setNext] = useState(null);
  const [loading, setLoading] = useState(!demo);
  const [error, setError] = useState("");
  const base = "/organizations/" + id(org.id) + "/exams/mine";
  useEffect(() => {
    if (demo) return;
    const controller = new AbortController();
    setLoading(true);
    call(base + query({ after: cursor, limit: 25 }), {
      signal: controller.signal,
    })
      .then((res) => {
        setExams((previous) =>
          cursor ? [...previous, ...res.items] : res.items,
        );
        setNext(res.nextCursor);
      })
      .catch((e) => {
        if (e.name !== "AbortError") setError(e.message);
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [base, call, cursor, demo]);
  return (
    <div className="content">
      <div className="page-heading">
        <div>
          <h1>我的考试</h1>
          <p>查看已为你安排的考试和参加状态。</p>
        </div>
      </div>
      <Notice error>{error}</Notice>
      <div className="exam-list">
        {exams.map((exam) => {
          const state =
            outcomes[exam.participation] ||
            outcomes[exam.state] ||
            (exam.phase === "UPCOMING"
              ? "未开始"
              : exam.phase === "ENDED"
                ? "已结束"
                : "可参加");
          return (
            <article className="exam-list-card" key={exam.id}>
              <span className="stat-icon blue">
                <ClipboardCheck size={23} />
              </span>
              <div>
                <h2>{exam.title}</h2>
                <p>
                  <Clock3 size={15} /> {exam.durationMinutes} 分钟
                  {exam.startAt &&
                    " · " +
                      new Date(instant(exam.startAt)).toLocaleString("zh-CN", {
                        hour12: false,
                      })}
                </p>
              </div>
              <span className="type-pill">{state}</span>
              <div className="platform-actions">
                {!demo && (exam.phase === "ENDED" || exam.participation === "SUBMITTED") &&
                  exam.state === "PUBLISHED" &&
                  <button type="button" className="secondary" onClick={() => setSelectedResult(exam)}>查看成绩</button>}
                {state === "可参加" && <button type="button" className="primary" onClick={() => open(exam)}>
                  {exam.participation === "IN_PROGRESS" ? "继续作答" : "进入考试"} <ArrowRight size={17} />
                </button>}
              </div>
            </article>
          );
        })}
      </div>
      {selectedResult && <PersonalResult exam={selectedResult} {...{ org, call }} close={() => setSelectedResult(null)} />}
      {loading && <div className="empty">正在读取考试…</div>}
      {!loading && !error && !exams.length && (
        <div className="empty">
          <ClipboardCheck size={30} />
          <p>暂无考试安排</p>
        </div>
      )}
      {next && (
        <button
          className="secondary more"
          disabled={loading}
          onClick={() => setCursor(next)}
        >
          加载更多
        </button>
      )}
    </div>
  );
}

export function Attempt({ org, demo, exam, call, back }) {
  const [paper, setPaper] = useState(null);
  const [position, setPosition] = useState(0);
  const [marked, setMarked] = useState(new Set());
  const [answers, setAnswers] = useState({});
  const [clock, setClock] = useState(Date.now());
  const [deadline, setDeadline] = useState(0);
  const [loading, setLoading] = useState(false);
  const [saveState, setSaveState] = useState("已保存");
  const [error, setError] = useState("");
  const [closed, setClosed] = useState("");
  const [confirm, setConfirm] = useState(false);
  const editing = useRef({
    revision: 0,
    dirty: {},
    writing: false,
    sealed: false,
    submit: null,
  });
  const timer = useRef();
  const route =
    "/organizations/" + id(org.id) + "/exams/" + id(exam.id) + "/attempt";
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
      const session = await call(route + "/start", { method: "POST" });
      const attempt = session.attempt;
      if (!attempt || attempt.state !== "IN_PROGRESS") {
        setClosed(
          outcomes[attempt?.state || session.participation] || "考试已关闭",
        );
        return;
      }
      editing.current.revision = attempt.revision;
      setAnswers(attempt.answers || {});
      setClock(Date.now());
      setDeadline(
        Date.now() + instant(attempt.deadlineAt) - instant(session.serverNow),
      );
      setPaper(await call(route + "/paper"));
    } catch (e) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  }

  async function write(submit = false) {
    const state = editing.current;
    if (state.sealed || state.writing || (!submit && state.submit)) return;
    if (submit && !state.submit)
      state.submit = { revision: state.revision, answers: { ...state.dirty } };
    const changes = state.submit || {
      revision: state.revision,
      answers: { ...state.dirty },
    };
    if (!submit && !Object.keys(changes.answers).length) return;
    clearTimeout(timer.current);
    state.writing = true;
    setSaveState(submit ? "正在交卷…" : "正在保存…");
    setError("");
    try {
      const res = demo
        ? { accepted: true, attempt: { revision: state.revision + 1 } }
        : await call(route + (submit ? "/submit" : "/answers"), {
            method: submit ? "POST" : "PUT",
            body: changes,
          });
      if (!res.accepted || submit) {
        state.sealed = true;
        setConfirm(false);
        setClosed(
          res.accepted
            ? "交卷成功"
            : outcomes[res.attempt?.state] || "作答已截止",
        );
        return;
      }
      state.revision = res.attempt.revision;
      for (const [key, value] of Object.entries(changes.answers))
        if (state.dirty[key] === value) delete state.dirty[key];
      setSaveState(Object.keys(state.dirty).length ? "待保存" : "已保存");
      if (Object.keys(state.dirty).length)
        timer.current = setTimeout(() => write(), 700);
    } catch (e) {
      setSaveState(submit ? "交卷未确认" : "保存失败");
      setError(e.message);
      if (submit) setConfirm(false);
    } finally {
      state.writing = false;
    }
  }

  function edit(value) {
    const state = editing.current;
    if (!remaining || state.submit || state.sealed) return;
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
          <ArrowLeft size={17} /> 返回我的考试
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
          <ArrowLeft size={17} /> 返回考试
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
        <Notice>作答时间已结束。正式考试由服务端用已保存的答案结算。</Notice>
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
            change={remaining && !editing.current.submit ? edit : undefined}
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
              disabled={!position}
              onClick={() => setPosition(position - 1)}
            >
              上一题
            </button>
            <button
              className="primary"
              disabled={position === paper.items.length - 1}
              onClick={() => setPosition(position + 1)}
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
                onClick={() => setPosition(i)}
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
            disabled={!remaining || editing.current.writing}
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
                disabled={editing.current.writing}
                onClick={() => setConfirm(false)}
              >
                继续作答
              </button>
              <button
                className="primary"
                disabled={editing.current.writing}
                onClick={() => write(true)}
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
