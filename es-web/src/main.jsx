import React, { useCallback, useState } from "react";
import { createRoot } from "react-dom/client";
import { Access } from "./Access";
import { Bank } from "./Bank";
import { Attempt, Exams } from "./Exams";
import { Frame } from "./ui";
import { demoOrg } from "./data";
import { request } from "./api";
import "./styles.css";

function App() {
  const [token, setToken] = useState("");
  const [org, setOrg] = useState(null);
  const [page, setPage] = useState(import.meta.env.VITE_EXAM_ENTRY === "login" ? "access" : "bank");
  const [exam, setExam] = useState(null);
  const call = useCallback(
    (path, options) => request(path, token, options),
    [token],
  );
  async function select(target) {
    await call("/auth/organization", {
      method: "PUT",
      body: { orgId: target.id },
    });
    setOrg(target);
    setPage("bank");
  }
  async function logout() {
    try {
      await call("/auth/logout", { method: "POST" });
    } catch (e) {
      if (e.status !== 401) throw e;
    }
    setToken("");
    setOrg(null);
    setPage("bank");
  }
  if (page === "access")
    return (
      <Access
        token={token}
        connect={setToken}
        select={select}
        leave={logout}
        back={() => setPage("bank")}
      />
    );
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
      onAccount={() => setPage("access")}
    >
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
