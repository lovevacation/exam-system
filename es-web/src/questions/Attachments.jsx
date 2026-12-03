/** 上传和维护题目附件引用。 */
import React, { useEffect, useState } from "react";
import { id } from "../api";
import { Dialog, downloadFile, Notice } from "../ui";

const formats = "image/png,image/jpeg,image/gif,image/webp,application/pdf";

export function ImagePreview({ file, url, call, close }) {
  const [source, setSource] = useState("");
  const [error, setError] = useState("");

  useEffect(() => {
    const controller = new AbortController();
    let objectUrl;
    call(url, { blob: true, signal: controller.signal })
      .then((blob) => {
        if (controller.signal.aborted) return;
        if (!formats.split(",").slice(0, -1).includes(blob.type)) {
          setError("该附件无法预览为图片。");
          return;
        }
        objectUrl = URL.createObjectURL(blob);
        setSource(objectUrl);
      })
      .catch((failure) => { if (!controller.signal.aborted) setError(failure.message); });
    return () => {
      controller.abort();
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [call, url]);

  return (
    <Dialog title={file.fileName} close={close}>
      <div className="dialog-content">
        <Notice error>{error}</Notice>
        {source ? <img className="question-image-preview" src={source} alt={file.fileName} /> : !error && <p role="status">正在读取图片…</p>}
      </div>
    </Dialog>
  );
}

export function AttachmentFields({ purpose, values, change, files, upload, preview, path, call, showError }) {
  const [existing, setExisting] = useState("");
  const names = new Map(files.map((item) => [item.id, item]));
  const available = files.filter((item) => item.purpose === purpose && !values.includes(item.id));
  const label = purpose === "BODY" ? "题面附件" : "答案附件";
  return (
    <fieldset className="question-attachments">
      <legend>{label}</legend>
      {values.length ? <ul>{values.map((fileId, index) => {
        const file = names.get(fileId);
        const url = path + "/" + id(fileId);
        return (
          <li key={fileId}>
            <span>{file?.fileName || label + " " + (index + 1)}</span>
            <div className="platform-actions">
              {file?.mimeType.startsWith("image/") && <button className="text-button" type="button"
                onClick={() => preview(file, url)}>预览图片</button>}
              <button className="text-button" type="button" onClick={() =>
                downloadFile(call, url, file?.fileName).catch((failure) => showError(failure.message))}>下载</button>
              <button className="text-button" type="button" onClick={() =>
                change(values.filter((value) => value !== fileId))}>移除此处附件</button>
            </div>
          </li>
        );
      })}</ul> : <p>暂无附件。</p>}
      <>
        <label>上传{label}<input type="file" accept={formats} onChange={(event) => {
          const file = event.target.files[0];
          event.target.value = "";
          if (file) upload(purpose, file, (fileId) => change([...values, fileId]));
        }} /></label>
        {available.length > 0 && (
          <div className="question-line">
            <label>已有{label}<select value={existing} onChange={(event) => setExisting(event.target.value)}>
              <option value="">请选择</option>
              {available.map((item) => <option key={item.id} value={item.id}>{item.fileName}</option>)}
            </select></label>
            <button className="secondary" type="button"
              disabled={!available.some((item) => item.id === existing)} onClick={() => {
                change([...values, existing]);
                setExisting("");
              }}>添加到此处</button>
          </div>
        )}
      </>
    </fieldset>
  );
}
