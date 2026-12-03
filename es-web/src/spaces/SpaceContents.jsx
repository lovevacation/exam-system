/** 按目录浏览空间内容及可访问的资源引用。 */
import React, { useEffect, useState } from "react";
import { Folder, GitFork, Plus, Share2 } from "lucide-react";
import { id, query } from "../api";
import { Hierarchy } from "../components/Hierarchy";
import { Dialog, downloadFile, Notice, QuestionBody } from "../ui";
import { Selector } from "../management/forms";
import { pathName } from "../management/scope";
import { useOffsetList } from "../useOffsetList";
import { ExamArchives, ExamResource } from "./ExamArchives";
import { useDirectoryChoices } from "./useDirectoryChoices";

const typeLabels = {
  QUESTION: "题目", PAPER: "试卷", SNAPSHOT: "试卷快照", ATTEMPT: "答卷", RESULT: "成绩",
};
const archivedTypes = new Set(["SNAPSHOT", "ATTEMPT", "RESULT"]);
const unshareable = new Set(["ATTEMPT", "RESULT"]);
const directoryOrder = new Intl.Collator("zh-CN", { numeric: true });

function refName(row) {
  return row.title || `${typeLabels[row.type] || row.type} · ${row.id.slice(0, 8)}`;
}

function ListStatus({ list, empty, label }) {
  return (
    <>
      {list.loading && <p role="status">正在读取{label}…</p>}
      {list.error && <><Notice error>{list.error}</Notice><button className="secondary" type="button" onClick={list.retry}>重试</button></>}
      {!list.loading && !list.error && list.items.length === 0 && <p>{empty}</p>}
      {(list.next || list.previous) && <div className="platform-actions" aria-label={label + "分页"}>
        <button className="secondary" type="button" disabled={!list.previous || list.loading} onClick={list.previous}>上一页</button>
        <button className="secondary" type="button" disabled={!list.next || list.loading} onClick={list.next}>下一页</button>
      </div>}
    </>
  );
}

function DirectoryChoice({ choices, label, name, initial = "" }) {
  const [value, setValue] = useState(initial);
  const index = new Map(choices.items.map((item) => [item.id, item]));
  return <>
    <Selector {...{ label, name, value }} onChange={setValue} items={choices.items} text={(item) => pathName(item, index)} optional />
    {choices.loading && <p role="status">正在读取可选目录…</p>}
    <Notice error>{choices.error}</Notice>
  </>;
}

function DirectoryEditor({ directory, choices, parent, save, close, busy, error }) {
  return (
    <Dialog title={directory ? "重命名目录" : "新建目录"} close={close}>
      <form className="space-dialog-form" onSubmit={(event) => {
        event.preventDefault();
        const form = new FormData(event.currentTarget);
        save(form.get("name"), form.get("parent") || null);
      }}>
        <Notice error>{error}</Notice>
        <label>目录名称<input name="name" required maxLength={200} defaultValue={directory?.name || ""} /></label>
        {!directory && <DirectoryChoice name="parent" label="上级目录（留空为根目录）" choices={choices} initial={parent} />}
        <button className="primary" disabled={busy || (!directory && (choices.loading || !!choices.error))}>保存目录</button>
      </form>
    </Dialog>
  );
}

function QuestionPreview({ questionPath, call, close }) {
  const [question, setQuestion] = useState(null);
  const [error, setError] = useState("");
  useEffect(() => {
    const controller = new AbortController();
    call(questionPath, { signal: controller.signal })
      .then((data) => { if (!controller.signal.aborted) setQuestion(data); })
      .catch((failure) => { if (!controller.signal.aborted) setError(failure.message); });
    return () => controller.abort();
  }, [call, questionPath]);

  function attachment(file) {
    downloadFile(call, questionPath + "/versions/" + id(question.versionId) + "/attachments/" + id(file))
      .catch((failure) => setError(failure.message));
  }

  return (
    <Dialog title={question?.content.title || "查看题目"} close={close}>
      <div className="dialog-content">
        <Notice error>{error}</Notice>
        {question ? <QuestionBody content={question.content} attachment={attachment} /> : !error && <p role="status">正在读取题面…</p>}
      </div>
    </Dialog>
  );
}

function ShareForm({ call, base, sourceSpaces, sourceId, setSource, choices, destination, save, busy, error }) {
  const refs = useOffsetList(call, sourceId && base + "/spaces/" + id(sourceId) + "/references");
  const allowed = refs.items.filter((item) => !unshareable.has(item.type));

  return (
    <form className="space-dialog-form" onSubmit={(event) => {
      event.preventDefault();
      const form = new FormData(event.currentTarget);
      save(form.get("reference"), form.get("target") || null);
    }}>
      <Notice error>{error}</Notice>
      <Selector label="来源空间" items={sourceSpaces} value={sourceId} onChange={setSource} />
      {sourceId && <>
        <Selector key={refs.items[0]?.id} name="reference" label="来源引用" items={allowed} text={refName} />
        <ListStatus list={refs} label="来源引用" empty="此页没有引用。" />
        {!refs.loading && !refs.error && refs.items.length > 0 && !allowed.length && <Notice>本页没有可共享的引用。</Notice>}
      </>}
      <DirectoryChoice name="target" label="目标目录（留空为根目录）" choices={choices} initial={destination} />
      <button className="primary" disabled={busy || !allowed.length || choices.loading || !!choices.error}>添加引用</button>
    </form>
  );
}

function ShareDialog({ call, base, sourceSpaces, choices, destination, save, close, busy, error }) {
  const [sourceId, setSource] = useState("");
  return (
    <Dialog title="共享资源引用" close={close}>
      <ShareForm key={sourceId} {...{ call, base, sourceSpaces, sourceId, setSource, choices, destination, save, busy, error }} />
    </Dialog>
  );
}

function ResourceList({ path, call, refresh, index, open, canMaintain, busy, removeReference }) {
  const references = useOffsetList(call, path, refresh);
  return <>
    <ul className="space-records">
      {references.items.map((row) => <li key={row.id}>
        <div><strong>{refName(row)}</strong>
          <small>{typeLabels[row.type] || row.type} · {row.directoryId
            ? pathName(index.get(row.directoryId), index) || "目录加载中" : "根目录"}</small></div>
        <div className="platform-actions">
          {row.type === "QUESTION" && <button type="button" className="text-button" aria-label={`查看 ${refName(row)}`}
            onClick={() => open({ kind: "question", row })}>查看题面</button>}
          {archivedTypes.has(row.type) && <button type="button" className="text-button" onClick={() =>
            open({ kind: "exam-resource", row })}>查看归档{typeLabels[row.type]}</button>}
          {canMaintain && <button type="button" className="text-button" disabled={busy} aria-label={`移除 ${refName(row)}`}
            onClick={() => removeReference(row)}>移除引用</button>}
        </div>
      </li>)}
    </ul>
    <ListStatus list={references} label="引用" empty="当前筛选下没有资源。" />
  </>;
}

export function SpaceContents({ base, item, call, sources, run, refresh, busy, writeError, clearWriteError }) {
  const path = base + "/spaces/" + id(item.space.id);
  const directories = useDirectoryChoices(call, path + "/directories", true, refresh);
  const [scope, setScope] = useState("");
  const [type, setType] = useState("");
  const [dialog, setDialog] = useState(null);
  const canMaintain = item.effectiveLevel >= 2;
  const index = new Map(directories.items.map((entry) => [entry.id, entry]));
  const directory = index.get(scope);
  const selection = directory?.id || (scope === "root" ? "root" : "");
  const destination = directory?.id || "";
  const title = directory ? pathName(directory, index) : selection === "root" ? "根目录" : "全部资源";
  const references = path + "/references" + query({ directoryId: selection, type });
  const tree = [
    { id: "root", label: "根目录" },
    ...[...directories.items]
      .sort((left, right) => directoryOrder.compare(left.name, right.name))
      .map((entry) => ({ id: entry.id, parentId: entry.parentId || "root", label: entry.name })),
  ];

  const close = () => setDialog(null);
  function open(next) {
    clearWriteError();
    setDialog(next);
  }

  function saveDirectory(name, parentId) {
    const target = dialog.directory;
    const operation = target
      ? () => call(path + "/directories/" + id(target.id), { method: "PUT", body: { revision: target.revision, name } })
      : () => call(path + "/directories", { method: "POST", body: { parentId, name } });
    run(operation, close);
  }

  function deleteDirectory() {
    if (window.confirm(`删除空目录「${directory.name}」？`)) {
      run(
        () => call(path + "/directories/" + id(directory.id) + query({ revision: String(directory.revision) }), { method: "DELETE" }),
        () => setScope(directory.parentId || "root"),
      );
    }
  }

  function removeReference(row) {
    if (window.confirm(`从当前空间移除「${refName(row)}」的引用？`)) {
      run(() => call(path + "/references/" + id(row.id), { method: "DELETE" }));
    }
  }

  return (
    <div className="hierarchy-workspace">
      <section className="platform-card hierarchy-panel">
        <header className="space-section-heading"><h2><Folder size={19} /> 目录</h2>
          {canMaintain && <button className="secondary" type="button" disabled={busy}
            onClick={() => open({ kind: "directory" })}><Plus size={16} /> 新建目录</button>}
        </header>
        <button type="button" className="hierarchy-label space-all-resources" aria-current={!selection ? "true" : undefined}
          onClick={() => setScope("")}>全部资源</button>
        <Hierarchy label="空间目录" nodes={tree} selected={selection} onSelect={setScope} />
        {directories.loading && <p role="status">正在读取目录…</p>}
        <Notice error>{directories.error}</Notice>
        {directories.error && <button type="button" className="secondary" onClick={directories.retry}>重新读取目录</button>}
      </section>
      <section className="platform-card question-fields">
        <header className="space-section-heading"><h2><GitFork size={19} /> 资源引用</h2>
          {canMaintain && sources.length > 0 && <button className="secondary" type="button" disabled={busy}
            onClick={() => open({ kind: "share" })}><Share2 size={16} /> 共享资源</button>}
        </header>
        <div className="space-section-heading">
          <p className="space-directory-path">{title}</p>
          {directory && canMaintain && <div className="platform-actions">
            <button className="text-button" type="button" disabled={busy} aria-label={`重命名 ${directory.name}`}
              onClick={() => open({ kind: "directory", directory })}>重命名</button>
            <button className="text-button" type="button" disabled={busy} aria-label={`删除 ${directory.name}`}
              onClick={deleteDirectory}>删除目录</button>
          </div>}
        </div>
        <label>资源类型<select value={type} onChange={(event) => setType(event.target.value)}>
          <option value="">全部类型</option>
          {Object.entries(typeLabels).map(([value, text]) => <option key={value} value={value}>{text}</option>)}
        </select></label>
        <ResourceList key={references} path={references} {...{ call, refresh, index, open, canMaintain, busy, removeReference }} />
      </section>
      {!item.space.publicRead && <ExamArchives {...{ call, path, canMaintain }} />}
      {dialog?.kind === "exam-resource" && <ExamResource row={dialog.row}
        path={path + "/refs/" + id(dialog.row.id) + "/exam-content"} {...{ call, close }} />}
      {canMaintain && dialog?.kind === "directory" && <DirectoryEditor directory={dialog.directory} choices={directories}
        parent={destination} error={writeError} save={saveDirectory} {...{ close, busy }} />}
      {dialog?.kind === "question" && <QuestionPreview questionPath={path + "/questions/refs/" + id(dialog.row.id)} {...{ call, close }} />}
      {canMaintain && dialog?.kind === "share" && <ShareDialog
        {...{ call, base, close, busy, destination }} sourceSpaces={sources} choices={directories} error={writeError}
        save={(sourceRefId, directoryId) => run(() => call(path + "/references", { method: "POST", body: { sourceRefId, directoryId } }), () => {
          if (selection) setScope(directoryId || "root");
          close();
        })}
      />}
    </div>
  );
}
