import React, { useCallback, useState } from "react";
import { createRoot } from "react-dom/client";
import { Access } from "./Access";
import { Bank } from "./Bank";
import { Attempt, Exams } from "./Exams";
import { Frame, Notice } from "./ui";
import { OrganizationPicker, Platform } from "./Platform";
import { demoOrg } from "./data";
import { request } from "./api";
import "./styles.css";

function App() {
  const [token, setToken] = useState("");
  const [account, setAccount] = useState(null);
  const [error, setError] = useState("");
  const [org, setOrg] = useState(null);
  const entry = import.meta.env.VITE_EXAM_ENTRY;
  const [page, setPage] = useState(entry === "demo" ? "bank" : entry === "login" ? "access" : "platform");
  const [exam, setExam] = useState(null);
  const call = useCallback(
    (path, options) => request(path, token, options),
    [token],
  );
  const select = useCallback(async (target) => {
    await call("/auth/organization", {
      method: "PUT",
      body: { orgId: target.id },
    });
    setOrg(target);
    setPage("bank");
  }, [call]);

  async function connect(accessToken) {
    const profile = await request("/me/platform-access", accessToken);
    setToken(accessToken);
    setAccount(profile);
    setPage(profile.platformAdmin ? "management" : "platform");
  }

  async function openPlatform() {
    setError("");
    try {
      if (org) await call("/auth/organization", { method: "DELETE" });
    } catch (e) {
      if (e.status !== 401) {
        setError(e.message);
        return;
      }
      setToken("");
      setAccount(null);
      setOrg(null);
      setPage("platform");
      return;
    }
    setOrg(null);
    setExam(null);
    setPage(account?.platformAdmin ? "management" : "platform");
  }

  async function logout() {
    try {
      await call("/auth/logout", { method: "POST" });
    } catch (e) {
      if (e.status !== 401) throw e;
    }
    setToken("");
    setAccount(null);
    setOrg(null);
    setPage("platform");
  }

  if (page === "access") return <Access connect={connect} back={() => setPage("platform")} />;
  if (page === "organizations") {
    return <OrganizationPicker call={call} select={select} back={openPlatform} />;
  }
  if (page === "platform" || page === "management") {
    return <Platform account={account} call={call} section={page} go={setPage} logout={logout} />;
  }
  const demo = !org;
  if (page === "attempt")
    return (
      <main className="attempt-page">
        <Attempt
          org={org || demoOrg}
          demo={demo}
          call={call}
          exam={exam}
          back={() => setPage("exams")}
        />
      </main>
    );
  return (
    <Frame
      page={page}
      go={setPage}
      org={org || demoOrg}
      demo={demo}
      onAccount={openPlatform}
    >
      <Notice error>{error}</Notice>
      {page === "bank" && (
        <Bank
          key={org?.id || "demo"}
          org={org || demoOrg}
          demo={demo}
          call={call}
          go={setPage}
        />
      )}
      {page === "exams" && (
        <Exams
          org={org || demoOrg}
          demo={demo}
          call={call}
          open={(x) => {
            setExam(x);
            setPage("attempt");
          }}
        />
      )}
    </Frame>
  );
}

createRoot(document.getElementById("root")).render(<App />);
