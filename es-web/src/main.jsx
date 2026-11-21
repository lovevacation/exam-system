import React, { useCallback, useEffect, useState } from "react";
import { createRoot } from "react-dom/client";
import { BookOpen, ClipboardCheck, Settings } from "lucide-react";
import { Access } from "./Access";
import { Bank } from "./Bank";
import { Attempt, Exams } from "./Exams";
import { Frame, Notice } from "./ui";
import { OrganizationPicker, Platform } from "./Platform";
import { OrganizationManagement } from "./OrganizationManagement";
import { demoOrg } from "./data";
import { id, request } from "./api";
import "./styles.css";

const workspacePages = [
  { key: "bank", label: "题库管理", icon: BookOpen, component: Bank },
  { key: "exams", label: "我的考试", icon: ClipboardCheck, component: Exams },
  { key: "org-management", label: "机构管理", icon: Settings, component: OrganizationManagement, requiresManagement: true },
];

function App() {
  const [token, setToken] = useState("");
  const [account, setAccount] = useState(null);
  const [error, setError] = useState("");
  const [org, setOrg] = useState(null);
  const [management, setManagement] = useState(null);
  const entry = import.meta.env.VITE_EXAM_ENTRY;
  const [page, setPage] = useState(entry === "demo" ? "bank" : entry === "login" ? "access" : "platform");
  const [exam, setExam] = useState(null);
  const call = useCallback(
    (path, options) => request(path, token, options),
    [token],
  );
  const updateManagementNodes = useCallback((orgId, nodes) => {
    setManagement({ orgId, nodes });
  }, []);
  useEffect(() => {
    if (!org) return;
    const controller = new AbortController();
    call("/organizations/" + id(org.id) + "/management-nodes", { signal: controller.signal })
      .then((nodes) => {
        if (!controller.signal.aborted) updateManagementNodes(org.id, nodes);
      })
      .catch((e) => {
        if (!controller.signal.aborted) setError("无法读取机构管理入口。" + e.message);
      });
    return () => controller.abort();
  }, [call, org, updateManagementNodes]);
  const select = useCallback(async (target) => {
    await call("/auth/organization", {
      method: "PUT",
      body: { orgId: target.id },
    });
    setError("");
    setManagement(null);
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
  const managementNodes = org && management?.orgId === org.id ? management.nodes : [];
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
  const active = workspacePages.find((item) => item.key === page) || workspacePages[0];
  const menu = workspacePages.filter((item) => !item.requiresManagement || managementNodes.length > 0);
  const Page = active.component;
  return (
    <Frame
      page={active}
      menu={menu}
      go={setPage}
      org={org || demoOrg}
      demo={demo}
      onAccount={openPlatform}
    >
      <Notice error>{error}</Notice>
      <Page
        key={active.key + ":" + (org?.id || "demo")}
        org={org || demoOrg}
        demo={demo}
        call={call}
        go={setPage}
        contexts={managementNodes}
        updateContexts={updateManagementNodes}
        open={(item) => {
          setExam(item);
          setPage("attempt");
        }}
      />
    </Frame>
  );
}

createRoot(document.getElementById("root")).render(<App />);
