/** 维护各工作区复用的界面与作答控件。 */
import React, { useEffect, useState } from "react";
import {
  BookOpen,
  Check,
  ChevronDown,
  LayoutGrid,
  ArrowLeft,
  Menu,
  X,
} from "lucide-react";
import { id } from "./api";

export function Brand() {
  return (
    <div className="brand">
      <span className="brand-icon">
        <BookOpen size={21} />
      </span>
      <div>
        <strong>考务台</strong>
        <small>Exam System</small>
      </div>
    </div>
  );
}

export function Frame({ page, menu, go, org, demo, onAccount, children }) {
  const [mobile, setMobile] = useState(false);
  return (
    <div className="shell">
      {mobile && (
        <button
          className="mobile-overlay"
          aria-label="关闭菜单"
          onClick={() => setMobile(false)}
        />
      )}
      <aside className={"sidebar" + (mobile ? " sidebar-open" : "")}>
        <Brand />
        <div className="workspace-mark">
          <span className="workspace-icon">
            <LayoutGrid size={16} />
          </span>
          <div>
            <strong>{org.name}</strong>
            <small>机构工作区</small>
          </div>
        </div>
        <nav id="workspace-navigation" className="workspace-nav" aria-label="工作台导航">
          {menu.map((group) => (
            <div key={group.key} className="workspace-nav-group" role="group" aria-labelledby={"workspace-group-" + group.key}>
              <p id={"workspace-group-" + group.key} className="nav-caption">{group.label}</p>
              {group.pages.map(({ key, label, section, icon: Icon }, index) => (
                <React.Fragment key={key}>
                  {section && section !== group.pages[index - 1]?.section &&
                    <p className="nav-section-caption">{section}</p>}
                  <button
                    type="button"
                    className={"nav-item" + (page.key === key ? " active" : "")}
                    aria-current={page.key === key ? "page" : undefined}
                    onClick={() => {
                      go(key);
                      setMobile(false);
                    }}
                  >
                    <Icon size={19} aria-hidden="true" />
                    {label}
                  </button>
                </React.Fragment>
              ))}
            </div>
          ))}
        </nav>
        <div className="sidebar-bottom">
          <div className="profile">
            <span className="avatar">{org.name[0]}</span>
            <div>
              <strong>{demo ? "演示工作区" : org.name}</strong>
              <small>{demo ? "本地演示数据" : "当前会话"}</small>
            </div>
          </div>
          <button className="account-link" onClick={onAccount}>
            <ArrowLeft size={17} /> 返回平台
          </button>
        </div>
      </aside>
      <div className="main-column">
        <header className="topbar">
          <div className="crumb">
            <button
              className="icon-button mobile-menu"
              aria-label={mobile ? "收起菜单" : "打开菜单"}
              aria-controls="workspace-navigation"
              aria-expanded={mobile}
              onClick={() => setMobile(!mobile)}
            >
              <Menu size={22} />
            </button>
            <LayoutGrid size={16} />
            <span>工作台</span>
            <span className="slash">/</span>
            <strong>{page.label}</strong>
          </div>
          <button className="organization-button" onClick={onAccount}>
            <span className={demo ? "status-dot muted-dot" : "status-dot"} />
            {org.name}
            <ChevronDown size={15} />
          </button>
        </header>
        <main id="main-content">{children}</main>
      </div>
    </div>
  );
}

export function Notice({ children, error = false }) {
  return children ? (
    <div
      role={error ? "alert" : "status"}
      className={"notice" + (error ? " notice-error" : "")}
    >
      {children}
    </div>
  ) : null;
}

export function PageControls({ page, label }) {
  return <>
    <Notice error>{page.error}</Notice>
    {page.busy && <p role="status">正在读取{label}…</p>}
    {page.error && <button type="button" className="secondary" onClick={page.retry}>重试读取{label}</button>}
    {page.next && !page.error && <button type="button" className="secondary" disabled={page.busy} onClick={page.more}>加载更多{label}</button>}
  </>;
}

export function Dialog({ title, children, close }) {
  const ref = React.useRef(null);
  useEffect(() => {
    const dialog = ref.current;
    dialog.showModal();
    return () => dialog.close();
  }, []);
  return (
    <dialog
      ref={ref}
      className="dialog"
      onCancel={(event) => {
        event.preventDefault();
        close();
      }}
    >
      <header>
        <h2>{title}</h2>
        <button type="button" className="icon-button" onClick={close} aria-label="关闭">
          <X size={20} />
        </button>
      </header>
      {children}
    </dialog>
  );
}

export function QuestionBody({ content, answer, change, attachment }) {
  const b = content.body || {};
  const readOnly = !change;
  const selected = answer || {};
  const format = (option) =>
    typeof option === "string" ? option : option.text;
  const options =
    content.type === "BOOLEAN"
      ? [
          { id: true, text: "正确" },
          { id: false, text: "错误" },
        ]
      : b.options || [];
  function optionValue(key) {
    if (content.type === "BOOLEAN") return selected.value === key;
    if (content.type === "MULTIPLE")
      return (selected.optionIds || []).includes(key);
    return selected.optionId === key;
  }
  function select(key) {
    if (content.type === "BOOLEAN") change({ value: key });
    else if (content.type === "MULTIPLE") {
      const set = new Set(selected.optionIds || []);
      if (set.has(key)) set.delete(key);
      else set.add(key);
      change(set.size ? { optionIds: [...set] } : null);
    } else change({ optionId: key });
  }
  return (
    <div className="question-body">
      {b.text && b.text !== content.title && <p className="stem">{b.text}</p>}
      {(b.attachments || []).map(
        (file, index) =>
          attachment && (
            <button
              key={file}
              className="text-button"
              onClick={() => attachment(file)}
            >
              下载题面附件 {index + 1}
            </button>
          ),
      )}
      {options.map((option, index) => {
        const checked = optionValue(option.id);
        return (
          <button
            className={"answer-option" + (checked ? " checked" : "")}
            disabled={readOnly}
            aria-pressed={checked}
            onClick={() => select(option.id)}
            key={String(option.id)}
          >
            <span className="option-letter">
              {String.fromCharCode(65 + index)}
            </span>
            <span>{format(option)}</span>
            {checked && <Check size={18} />}
          </button>
        );
      })}
      {readOnly && content.type === "TEXT" && selected.text && <p className="answer-text">{selected.text}</p>}
      {readOnly && content.type === "FILL" && answer && (b.blanks || []).map((key, i) =>
        <p key={key}>填空 {i + 1} · {selected.blanks?.[key] ?? "未作答"}</p>
      )}
      {!readOnly && content.type === "TEXT" && (
        <textarea
          className="field"
          rows={6}
          placeholder="在此输入答案"
          aria-label="简答答案"
          value={selected.text || ""}
          onChange={(e) =>
            change(e.target.value ? { text: e.target.value } : null)
          }
        />
      )}
      {!readOnly &&
        content.type === "FILL" &&
        (b.blanks || []).map((key, i) => (
          <label className="answer-field" key={key}>
            填空 {i + 1}
            <input
              className="field"
              value={selected.blanks?.[key] || ""}
              onChange={(e) => {
                const blanks = { ...selected.blanks };
                if (e.target.value) blanks[key] = e.target.value;
                else delete blanks[key];
                change(Object.keys(blanks).length ? { blanks } : null);
              }}
            />
          </label>
        ))}
      {content.type === "ORDER" &&
        (b.elements || []).map((item, i, all) => (
          <label className="answer-field" key={i}>
            第 {i + 1} 项
            <select
              className="field"
              value={selected.order?.[i] || ""}
              onChange={(e) => {
                const order = [...(selected.order || [])];
                order.splice(
                  i,
                  order.length - i,
                  ...(e.target.value ? [e.target.value] : []),
                );
                change(order.length ? { order } : null);
              }}
              disabled={readOnly || i > (selected.order || []).length}
            >
              <option value="">请选择</option>
              {all
                .filter(
                  (x) => !(selected.order || []).slice(0, i).includes(x.id),
                )
                .map((x) => (
                  <option key={x.id} value={x.id}>
                    {x.text}
                  </option>
                ))}
            </select>
          </label>
        ))}
      {content.type === "MATCH" &&
        (b.left || []).map((left) => (
          <label className="answer-field" key={left.id}>
            {left.text}
            <select
              className="field"
              disabled={readOnly}
              value={
                selected.pairs?.find((pair) => pair.leftId === left.id)
                  ?.rightId || ""
              }
              onChange={(e) => {
                const pairs = (selected.pairs || []).filter(
                  (pair) =>
                    pair.leftId !== left.id && pair.rightId !== e.target.value,
                );
                if (e.target.value)
                  pairs.push({ leftId: left.id, rightId: e.target.value });
                change(pairs.length ? { pairs } : null);
              }}
            >
              <option value="">请选择</option>
              {(b.right || []).map((x) => (
                <option key={x.id} value={x.id}>
                  {x.text}
                </option>
              ))}
            </select>
          </label>
        ))}
      {content.type === "COMPOSITE" &&
        (b.children || []).map((child, index) => (
          <section className="child-question" key={child.id}>
            <h3>
              {index + 1}. {child.content.title}
            </h3>
            <QuestionBody
              content={child.content}
              answer={selected.children?.[child.id]}
              attachment={attachment}
              change={
                !readOnly
                  ? (patch) => {
                      const children = { ...selected.children };
                      if (patch) children[child.id] = patch;
                      else delete children[child.id];
                      change(
                        Object.keys(children).length ? { children } : null,
                      );
                    }
                  : undefined
              }
            />
          </section>
        ))}
    </div>
  );
}

export function downloadFile(call, route, fileName) {
  return call(route, { blob: true }).then((blob) => {
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = fileName || decodeURIComponent(route.split("?")[0].split("/").at(-1));
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  });
}

export const questionPath = (org, row) =>
  "/organizations/" +
  id(org) +
  "/spaces/" +
  id(row.spaceId) +
  "/questions/refs/" +
  id(row.refId);
