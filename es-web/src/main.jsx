/** 恢复会话并协调平台、机构和各业务工作区导航。 */
import React, { useCallback, useEffect, useRef, useState } from "react";
import { createRoot } from "react-dom/client";
import { BookOpen, CalendarCheck, ClipboardCheck, ClipboardList, FilePenLine, FileStack, GraduationCap, Layers, NotebookPen, Settings } from "lucide-react";
import { Access } from "./Access";
import { Bank } from "./Bank";
import { BindingRecovery } from "./BindingRecovery";
import { Attempt, Exams } from "./Exams";
import { Brand, Frame, Notice } from "./ui";
import { OrganizationPicker, Platform } from "./Platform";
import { OrganizationManagement } from "./OrganizationManagement";
import { demoOrg } from "./data";
import { id, request } from "./api";
import { SpaceWorkspace } from "./spaces/SpaceWorkspace";
import { QuestionWorkspace } from "./questions/QuestionWorkspace";
import { PaperWorkspace } from "./papers/PaperWorkspace";
import { ExamWorkspace } from "./exam-organizer/ExamWorkspace";
import { GradingWorkspace } from "./grading/GradingWorkspace";
import { LearningWorkspace } from "./learning/LearningWorkspace";
import { ClassroomQuizOrganizer, MyClassroomQuizzes, quizBase } from "./layer-tasks/ClassroomQuizzes";
import { WrongQuestions } from "./learning/WrongQuestions";
import "./styles.css";
import "./layer-tasks/tasks.css";

const workspaceGroups = [
  {
    key: "learning",
    label: "个人学习",
    pages: [
      { key: "learning", label: "个人学习", icon: GraduationCap, component: LearningWorkspace, requiresOrganization: true },
      { key: "wrong-questions", label: "错题本", icon: NotebookPen, component: WrongQuestions, requiresOrganization: true },
    ],
  },
  {
    key: "layer-tasks",
    label: "任务中心",
    pages: [
      { key: "exams", label: "正式考试", section: "我的任务", icon: ClipboardCheck, component: Exams },
      { key: "quizzes", label: "课堂小测", section: "我的任务", icon: ClipboardCheck, component: MyClassroomQuizzes, requiresOrganization: true },
      { key: "grading", label: "阅卷工作台", section: "我的任务", icon: ClipboardList, component: GradingWorkspace, requiresOrganization: true },
      { key: "exam-organizer", label: "考试管理", section: "任务管理", icon: CalendarCheck, component: ExamWorkspace, requiresExamOrganization: true },
      { key: "quiz-organizer", label: "小测管理", section: "任务管理", icon: CalendarCheck, component: ClassroomQuizOrganizer, requiresQuizOrganization: true },
    ],
  },
  {
    key: "teaching",
    label: "教学资源",
    pages: [
      { key: "bank", label: "题库管理", icon: BookOpen, component: Bank },
      { key: "question-editor", label: "题目编辑", icon: FilePenLine, component: QuestionWorkspace, requiresQuestionEditing: true },
      { key: "papers", label: "组卷", icon: FileStack, component: PaperWorkspace, requiresPaperAssembly: true },
    ],
  },
  {
    key: "organization",
    label: "机构与空间",
    pages: [
      { key: "spaces", label: "空间工作区", icon: Layers, component: SpaceWorkspace, requiresOrganization: true },
      { key: "org-management", label: "机构管理", icon: Settings, component: OrganizationManagement, requiresManagement: true },
    ],
  },
];
const workspacePages = workspaceGroups.flatMap((group) => group.pages);
const defaultWorkspacePage = workspacePages.find((item) => item.key === "bank");

function App() {
  const [account, setAccount] = useState(null);
  const [error, setError] = useState("");
  const [org, setOrg] = useState(null);
  const [management, setManagement] = useState(null);
  const [capabilities, setCapabilities] = useState(null);
  const [examAccess, setExamAccess] = useState(null);
  const [quizAccess, setQuizAccess] = useState(null);
  const [editingQuestion, setEditingQuestion] = useState(null);
  const [cart, setCart] = useState([]);
  const [practice, setPractice] = useState(null);
  const unsaved = useRef(false);
  const reportUnsaved = useCallback((value) => { unsaved.current = value; }, []);
  const canLeave = () => !unsaved.current || window.confirm("当前编辑尚未保存。确定离开？");
  const entry = import.meta.env.VITE_EXAM_ENTRY;
  const [page, setPage] = useState(entry === "demo" ? "bank" : entry === "login" ? "access" : "platform");
  const [exam, setExam] = useState(null);
  const [restoring, setRestoring] = useState(entry !== "demo");
  const [restoreError, setRestoreError] = useState("");
  const [restoreAttempt, setRestoreAttempt] = useState(0);

  const reset = useCallback((page) => {
    setAccount(null);
    setOrg(null);
    setManagement(null);
    setCapabilities(null);
    setExamAccess(null);
    setQuizAccess(null);
    setCart([]);
    setPractice(null);
    setEditingQuestion(null);
    setExam(null);
    setPage(page);
  }, []);

  const establish = useCallback((session) => {
    setError("");
    setAccount(session);
    setOrg(session.organization);
    setManagement(null);
    setCapabilities(null);
    setExamAccess(null);
    setQuizAccess(null);
    setCart([]);
    setPractice(null);
    setEditingQuestion(null);
    setPage(session.organization ? "bank" : session.platformAdmin ? "management" : "platform");
  }, []);

  useEffect(() => {
    if (entry === "demo") return;
    const controller = new AbortController();
    request("/auth/browser-session", { signal: controller.signal })
      .then((session) => { if (!controller.signal.aborted) establish(session); })
      .catch((e) => {
        if (!controller.signal.aborted && e.status !== 401) setRestoreError(e.message);
      })
      .finally(() => { if (!controller.signal.aborted) setRestoring(false); });
    return () => controller.abort();
  }, [entry, establish, restoreAttempt]);

  useEffect(() => {
    function beforeUnload(event) {
      if (!unsaved.current) return;
      event.preventDefault();
      event.returnValue = "";
    }
    window.addEventListener("beforeunload", beforeUnload);
    return () => window.removeEventListener("beforeunload", beforeUnload);
  }, []);

  const call = useCallback(async (path, options) => {
    try {
      return await request(path, options);
    } catch (e) {
      if (e.status === 401 && !options?.signal?.aborted) reset("access");
      throw e;
    }
  }, [reset]);
  // 导航按机构保存权限投影。每次业务请求仍由服务端独立鉴权。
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
    call("/organizations/" + id(org.id) + "/permissions?node=" + id(org.rootNodeId), { signal: controller.signal })
      .then((permissions) => {
        if (!controller.signal.aborted) setCapabilities({ orgId: org.id, permissions });
      })
      .catch((e) => {
        if (!controller.signal.aborted) setError("无法读取业务入口资格。" + e.message);
      });
    call("/organizations/" + id(org.id) + "/exams/contexts", { signal: controller.signal })
      .then((contexts) => {
        if (!controller.signal.aborted) setExamAccess({ orgId: org.id, contexts });
      })
      .catch((e) => {
        if (!controller.signal.aborted) setError("无法读取考试管理入口。" + e.message);
      });
    call(quizBase(org) + "/contexts", { signal: controller.signal })
      .then((contexts) => {
        if (!controller.signal.aborted) setQuizAccess({ orgId: org.id, contexts });
      })
      .catch((e) => {
        if (!controller.signal.aborted) setError("无法读取小测管理入口。" + e.message);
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
    setCapabilities(null);
    setExamAccess(null);
    setQuizAccess(null);
    setCart([]);
    setPractice(null);
    setEditingQuestion(null);
    setOrg(target);
    setPage("bank");
  }, [call]);

  async function connect() {
    establish(await request("/auth/browser-session"));
  }

  async function openPlatform() {
    if (!canLeave()) return;
    setError("");
    try {
      if (org) await request("/auth/organization", { method: "DELETE" });
    } catch (e) {
      if (e.status === 401) reset("access");
      else setError(e.message);
      return;
    }
    setOrg(null);
    setManagement(null);
    setCapabilities(null);
    setExamAccess(null);
    setCart([]);
    setPractice(null);
    setEditingQuestion(null);
    setExam(null);
    setPage(account?.platformAdmin ? "management" : "platform");
  }

  async function logout() {
    try {
      await request("/auth/logout", { method: "POST" });
    } catch (e) {
      if (e.status !== 401) throw e;
    }
    reset("platform");
  }

  if (restoring || restoreError) {
    return (
      <main className="platform-main platform-picker">
        <Brand />
        {restoring ? <p role="status">正在恢复会话…</p> : (
          <>
            <Notice error>无法恢复会话。{restoreError}</Notice>
            <div className="platform-actions">
              <button className="primary" onClick={() => {
                setRestoreError("");
                setRestoring(true);
                setRestoreAttempt((value) => value + 1);
              }}>重试</button>
              <button className="secondary" onClick={() => {
                setRestoreError("");
                setPage("platform");
              }}>访问公开资源</button>
            </div>
          </>
        )}
      </main>
    );
  }
  if (page === "access") return <Access connect={connect} back={() => setPage("platform")} />;
  if (page === "organizations") {
    return <OrganizationPicker call={call} select={select} back={openPlatform} />;
  }
  if (page === "recover-binding" && account) {
    return <BindingRecovery call={call} back={openPlatform} />;
  }
  if (page === "platform" || page === "management") {
    return <Platform account={account} call={call} section={page} go={setPage} logout={logout} />;
  }
  function navigate(next) {
    if (page === next || !canLeave()) return;
    setEditingQuestion(null);
    setPage(next);
  }

  function openQuestion(row) {
    setEditingQuestion(row);
    setPage("question-editor");
  }

  const demo = !org;
  const canEditQuestions = Boolean(org && capabilities?.orgId === org.id && capabilities.permissions.QUESTION_MAINTAIN);
  const canLearn = Boolean(org && capabilities?.orgId === org.id && capabilities.permissions.SELF_LEARN);
  const canAssemble = Boolean(org && capabilities?.orgId === org.id && capabilities.permissions.PAPER_ASSEMBLE);
  const managementNodes = org && management?.orgId === org.id ? management.nodes : [];
  const examContexts = org && examAccess?.orgId === org.id ? examAccess.contexts : [];
  const quizContexts = org && quizAccess?.orgId === org.id ? quizAccess.contexts : [];
  if (page === "attempt")
    return (
      <main className="attempt-page">
        <Attempt
          org={org || demoOrg}
          demo={demo}
          call={call}
          exam={exam}
          attemptApi={exam?.attemptApi}
          back={() => setPage(exam?.attemptApi ? "quizzes" : "exams")}
        />
      </main>
    );
  const active = workspacePages.find((item) => item.key === page) || defaultWorkspacePage;
  const canSee = (item) =>
    (!item.requiresOrganization || org) && (!item.requiresManagement || managementNodes.length > 0)
      && (!item.requiresQuestionEditing || canEditQuestions) && (!item.requiresPaperAssembly || canAssemble)
      && (!item.requiresExamOrganization || examContexts.length > 0)
      && (!item.requiresQuizOrganization || quizContexts.length > 0);
  const menu = workspaceGroups
    .map((group) => ({ ...group, pages: group.pages.filter(canSee) }))
    .filter((group) => group.pages.length > 0);
  const Page = active.component;
  return (
    <Frame
      page={active}
      menu={menu}
      go={navigate}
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
        go={navigate}
        {...{ canEditQuestions, openQuestion, editingQuestion, reportUnsaved }}
        {...{ canLearn, cart, setCart, practice, setPractice }}
        addLearningPick={(pick) => setCart((items) => items.some((item) => item.questionId === pick.questionId)
          ? items.map((item) => item.questionId === pick.questionId ? { ...pick, maxScore: item.maxScore } : item)
          : items.length < 50 ? [...items, pick] : items)}
        practiceQuestion={(pick) => {
          setPractice(pick);
          navigate("learning");
        }}
        examContexts={examContexts}
        quizContexts={quizContexts}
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
