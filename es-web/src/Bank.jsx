/** 组合题库、题目预览及组卷入口。 */
import React, { useEffect, useState } from "react";
import {
  ArrowDownRight,
  ArrowRight,
  BookOpen,
  ChevronLeft,
  ChevronRight,
  FileText,
  Layers,
  ListChecks,
  Search,
  X,
} from "lucide-react";
import { demoQuestions, demoSpaces, difficulty, types } from "./data";
import { id, query } from "./api";
import { Dialog, Notice, QuestionBody, questionPath } from "./ui";
import { VersionPanel } from "./questions/VersionPanel";

export function Bank({ org, demo, call, go, canEditQuestions, openQuestion, canLearn, cart, addLearningPick, practiceQuestion }) {
  const [spaces, setSpaces] = useState(demo ? demoSpaces : []);
  const [space, setSpace] = useState("");
  const [search, setSearch] = useState("");
  const [type, setType] = useState("");
  const [level, setLevel] = useState("");
  const [cursors, setCursors] = useState([""]);
  const [result, setResult] = useState({ items: [], nextCursor: null });
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(!demo);
  const [detail, setDetail] = useState(null);
  const base = "/organizations/" + id(org.id);
  const after = cursors.at(-1);
  useEffect(() => {
    if (demo) return;
    const controller = new AbortController();
    async function load() {
      const all = [];
      let after = "";
      do {
        const page = await call(
          base + "/spaces" + query({ after, limit: 100 }),
          { signal: controller.signal },
        );
        all.push(
          ...page.items.filter((x) => x.effectiveLevel > 0).map((x) => ({ ...x.space, level: x.effectiveLevel })),
        );
        after = page.nextCursor;
      } while (after);
      if (all.length > 20) setSpace(all[0].id);
      setSpaces(all);
      if (!all.length) setLoading(false);
    }
    load().catch((e) => {
      if (e.name !== "AbortError") {
        setError(e.message);
        setLoading(false);
      }
    });
    return () => controller.abort();
  }, [base, call, demo]);

  useEffect(() => {
    if (!demo && !spaces.length) return;
    const controller = new AbortController();
    const filteredSpaces = space ? [space] : spaces.map((x) => x.id);
    const run = async () => {
      if (demo) {
        const items = demoQuestions.filter(
          (q) =>
            filteredSpaces.includes(q.spaceId) &&
            (!type || q.type === type) &&
            (!level || q.difficulty === level) &&
            (!search ||
              [q.title, ...q.tags].some((t) => t.includes(search.trim()))),
        );
        const from = Number(after || 0);
        setResult({
          items: items.slice(from, from + 6),
          nextCursor: items.length > from + 6 ? String(from + 6) : null,
        });
        return;
      }
      setLoading(true);
      setError("");
      try {
        const params = new URLSearchParams(
          query({
            q: search.trim(),
            type,
            difficulty: level,
            limit: 20,
            after,
          }),
        );
        filteredSpaces
          .slice(0, 20)
          .forEach((value) => params.append("spaceIds", value));
        setResult(
          await call(base + "/questions?" + params, {
            signal: controller.signal,
          }),
        );
      } catch (e) {
        if (e.name !== "AbortError") setError(e.message);
      } finally {
        if (!controller.signal.aborted) setLoading(false);
      }
    };
    const timer = setTimeout(run, demo ? 0 : 240);
    return () => {
      clearTimeout(timer);
      controller.abort();
    };
  }, [after, base, call, demo, level, search, space, spaces, type]);

  function filter(setter, value) {
    setter(value);
    setCursors([""]);
  }
  const name = (spaceId) => spaces.find((s) => s.id === spaceId)?.name || "—";
  return (
    <div className="content">
      <div className="page-heading">
        <div>
          <h1>题库管理</h1>
          <p>浏览机构内可访问的题目与版本。</p>
        </div>
        <span className={"mode-chip" + (demo ? "" : " live")}>
          <span className="status-dot" />
          {demo ? "演示模式" : "已连接机构"}
        </span>
      </div>
      {demo && (
        <section className="exam-banner">
          <div className="banner-copy">
            <span>
              <ClipboardLabel /> 作答体验
            </span>
            <h2>高等数学 · 阶段测验</h2>
            <p>5 道题 · 45 分钟</p>
            <button onClick={() => go("exams")} className="banner-button">
              进入考试 <ArrowRight size={17} />
            </button>
          </div>
          <div className="banner-art" aria-hidden="true">
            <div className="art-grid" />
            <div className="art-orbit" />
            <div className="art-folder">
              <FileText size={91} strokeWidth={1} />
            </div>
            <div className="art-check">
              <ListChecks size={40} strokeWidth={1.5} />
            </div>
          </div>
        </section>
      )}
      <div className="stats">
        <div className="stat">
          <span className="stat-icon blue">
            <Layers size={20} />
          </span>
          <div>
            <small>可访问空间</small>
            <strong>{spaces.length}</strong>
          </div>
        </div>
        <div className="stat">
          <span className="stat-icon mint">
            <BookOpen size={20} />
          </span>
          <div>
            <small>{demo ? "演示题目" : "本页题目"}</small>
            <strong>{demo ? demoQuestions.length : result.items.length}</strong>
          </div>
        </div>
        <div className="stat">
          <span className="stat-icon lavender">
            <ListChecks size={20} />
          </span>
          <div>
            <small>本页题型</small>
            <strong>{new Set(result.items.map((q) => q.type)).size}</strong>
          </div>
        </div>
      </div>
      <section className="table-card">
        <div className="table-heading">
          <div>
            <h2>题目列表</h2>
            <p>{space ? name(space) : "全部可访问空间"}</p>
          </div>
          <select
            className="field space-picker"
            aria-label="题库空间"
            value={space}
            onChange={(e) => filter(setSpace, e.target.value)}
          >
            <option value="" disabled={spaces.length > 20}>
              全部空间
            </option>
            {spaces.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}
              </option>
            ))}
          </select>
        </div>
        <div className="table-tools">
          <label className="search">
            <Search size={17} />
            <input
              aria-label="搜索题目"
              placeholder="搜索题目或题干"
              maxLength={200}
              value={search}
              onChange={(e) => filter(setSearch, e.target.value)}
            />
            {search && (
              <button
                className="icon-button"
                aria-label="清除搜索"
                onClick={() => filter(setSearch, "")}
              >
                <X size={15} />
              </button>
            )}
          </label>
          <select
            className="field"
            aria-label="题型"
            value={type}
            onChange={(e) => filter(setType, e.target.value)}
          >
            <option value="">全部题型</option>
            {Object.entries(types).map(([key, value]) => (
              <option key={key} value={key}>
                {value}
              </option>
            ))}
          </select>
          <select
            className="field"
            aria-label="难度"
            value={level}
            onChange={(e) => filter(setLevel, e.target.value)}
          >
            <option value="">全部难度</option>
            {Object.entries(difficulty).map(([key, value]) => (
              <option key={key} value={key}>
                {value}
              </option>
            ))}
          </select>
        </div>
        <Notice error>{error}</Notice>
        <div className="table-scroll">
          <table>
            <thead>
              <tr>
                <th>题目</th>
                <th>题型</th>
                <th>难度</th>
                <th>所属空间</th>
                <th>版本</th>
                <th>
                  <span className="sr-only">查看</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {!loading &&
                result.items.map((row) => (
                  <tr key={row.questionId}>
                    <td>
                      <button
                        className="question-link"
                        onClick={() => {
                          setDetail({
                            row,
                            content: demo ? row.content : null,
                          });
                        }}
                      >
                        {row.title}
                      </button>
                      <div className="tags">
                        {(row.tags || []).map((t) => (
                          <span key={t}>{t}</span>
                        ))}
                      </div>
                    </td>
                    <td>
                      <span className={"type-pill type-" + row.type}>
                        {types[row.type] || row.type}
                      </span>
                    </td>
                    <td>
                      <span
                        className={"difficulty difficulty-" + row.difficulty}
                      >
                        <i />
                        {difficulty[row.difficulty] || "—"}
                      </span>
                    </td>
                    <td>{name(row.spaceId)}</td>
                    <td>
                      <span className="version">v{row.versionNo}</span>
                    </td>
                    <td>
                      <button
                        className="icon-button row-open"
                        aria-label={"预览：" + row.title}
                        onClick={() => {
                          setDetail({
                            row,
                            content: demo ? row.content : null,
                          });
                        }}
                      >
                        <ChevronRight size={19} />
                      </button>
                    </td>
                  </tr>
                ))}
            </tbody>
          </table>
        </div>
        {(loading || (!result.items.length && !error)) && (
          <div className="empty">
            <BookOpen size={30} />
            <p>{loading ? "正在读取题库…" : "暂无符合条件的题目"}</p>
          </div>
        )}
        <footer className="table-footer">
          <span>
            第 {cursors.length} 页 · {result.items.length} 道题
          </span>
          <div className="pager">
            <button
              className="icon-button"
              aria-label="上一页"
              disabled={cursors.length === 1 || loading}
              onClick={() => setCursors((c) => c.slice(0, -1))}
            >
              <ChevronLeft size={18} />
            </button>
            <button
              className="icon-button"
              aria-label="下一页"
              disabled={!result.nextCursor || loading}
              onClick={() => setCursors((c) => [...c, result.nextCursor])}
            >
              <ChevronRight size={18} />
            </button>
          </div>
        </footer>
      </section>
      {detail && (
        <Dialog title="题目预览" close={() => setDetail(null)}>
          <div className="dialog-content">
            {demo ? <>
              <span className="type-pill">{types[detail.row.type]}</span>
              <h3>{detail.row.title}</h3>
              <QuestionBody content={detail.content} />
            </> : <VersionPanel path={questionPath(org.id, detail.row)} call={call} row={detail.row}
              canEdit={canEditQuestions && spaces.some((item) => item.id === detail.row.spaceId && item.level >= 2)}
              openEditor={openQuestion} renderActions={canLearn ? (view) => {
                if (view.state !== "ACTIVE") return null;
                const pick = {
                  questionId: view.questionId, title: view.content.title, versionNo: view.versionNo,
                  spaceId: detail.row.spaceId, refId: view.refId, versionId: view.versionId, maxScore: "1",
                };
                const existing = cart.find((item) => item.questionId === pick.questionId);
                const sameVersion = existing?.versionId === pick.versionId;
                return <div className="platform-actions">
                  <button type="button" className="secondary" onClick={() => practiceQuestion(pick)}>练习此题</button>
                  <button type="button" className="secondary" disabled={sameVersion || (!existing && cart.length >= 50)}
                    onClick={() => addLearningPick(pick)}>
                    {sameVersion ? "已加入自测" : existing ? "换成当前版本" : `加入自测（${cart.length} / 50）`}
                  </button>
                </div>;
              } : undefined} />}
          </div>
        </Dialog>
      )}
    </div>
  );
}

function ClipboardLabel() {
  return <ArrowDownRight size={15} />;
}
