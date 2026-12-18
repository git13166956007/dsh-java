import { lazy, Suspense, useEffect, useRef, useState } from "react";
import { Link, Route, Routes, useLocation, useNavigate } from "react-router-dom";
import {
  Activity,
  Bot,
  ChevronRight,
  Cpu,
  Database,
  Folder,
  Gauge,
  Library,
  MessageSquarePlus,
  MoreHorizontal,
  Plus,
  LoaderCircle,
  Server,
  Settings2,
  Trash2,
  Users,
  Workflow,
  Wrench,
  X,
} from "lucide-react";
import { api, type ConversationSummary, type RunSummary } from "@/utils/api";
import { ConfirmDialog } from "@/components/ConfirmDialog";
import ChatView from "@/views/ChatView";
const PlansView = lazy(() => import("@/views/PlansView"));
const AgentsView = lazy(() => import("@/views/AgentsView"));
const ConversationsView = lazy(() => import("@/views/ConversationsView"));
const ModelsView = lazy(() => import("@/views/ModelsView"));
const ToolsView = lazy(() => import("@/views/ToolsView"));
const McpView = lazy(() => import("@/views/McpView"));
const SkillsView = lazy(() => import("@/views/SkillsView"));
const MemoriesView = lazy(() => import("@/views/MemoriesView"));
const WorkspacesView = lazy(() => import("@/views/WorkspacesView"));
const TeamsView = lazy(() => import("@/views/TeamsView"));
const RunsView = lazy(() => import("@/views/RunsView"));
const MetricsView = lazy(() => import("@/views/MetricsView"));

const settings = [
  { to: "/models", label: "模型", icon: Cpu },
  { to: "/tools", label: "工具", icon: Wrench },
  { to: "/mcp", label: "MCP 服务", icon: Server },
  { to: "/skills", label: "Skills", icon: Library },
  { to: "/agents", label: "Agents", icon: Bot },
  { to: "/workspaces", label: "工作区", icon: Folder },
  { to: "/teams", label: "Teams", icon: Users },
  { to: "/memories", label: "记忆", icon: Database },
  { to: "/plans", label: "计划", icon: Workflow },
  { to: "/runs", label: "运行记录", icon: Activity },
  { to: "/metrics", label: "指标", icon: Gauge },
];

export default function App() {
  const location = useLocation();
  const navigate = useNavigate();
  const [conversations, setConversations] = useState<ConversationSummary[]>([]);
  const [runs, setRuns] = useState<RunSummary[]>([]);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [deleteTarget, setDeleteTarget] = useState<ConversationSummary | null>(null);
  const [sidebarOpen, setSidebarOpen] = useState(() => !window.matchMedia("(max-width: 767px)").matches);
  const settingsRef = useRef<HTMLDivElement>(null);
  const selectedId = new URLSearchParams(location.search).get("conversationId");

  async function loadConversations() {
    try {
      const [conversationItems, runItems] = await Promise.all([api.conversations(), api.runs()]);
      setConversations(conversationItems);
      setRuns(runItems);
    } catch {
      // Keep the last known list visible during a transient refresh failure.
    }
  }

  useEffect(() => {
    void loadConversations();
  }, [location.pathname, location.search]);

  useEffect(() => {
    const refresh = () => void loadConversations();
    window.addEventListener("aster:conversation-updated", refresh);
    const timer = window.setInterval(refresh, 2000);
    return () => {
      window.removeEventListener("aster:conversation-updated", refresh);
      window.clearInterval(timer);
    };
  }, []);

  const activeRunByConversation = new Map(
    runs
      .filter((run) => run.conversationId && run.status === "RUNNING")
      .sort((a, b) => String(b.startedAt || "").localeCompare(String(a.startedAt || "")))
      .map((run) => [run.conversationId as string, run]),
  );
  const orderedConversations = [...conversations].sort((a, b) => {
    const activeA = activeRunByConversation.get(a.id);
    const activeB = activeRunByConversation.get(b.id);
    if (activeA && activeB) {
      return String(activeB.startedAt || "").localeCompare(String(activeA.startedAt || ""));
    }
    if (activeA) return -1;
    if (activeB) return 1;
    return Date.parse(b.updatedAt) - Date.parse(a.updatedAt);
  });

  useEffect(() => {
    const close = (event: PointerEvent) => {
      if (!settingsRef.current?.contains(event.target as Node)) setSettingsOpen(false);
    };
    window.addEventListener("pointerdown", close);
    return () => window.removeEventListener("pointerdown", close);
  }, []);

  async function deleteConversation(id: string) {
    try {
      await api.deleteConversation(id);
      setConversations((items) => items.filter((item) => item.id !== id));
      if (selectedId === id) navigate("/");
    } catch {
      void loadConversations();
    }
  }

  return (
    <div className="flex h-full overflow-hidden bg-[#f7f9fb] text-slate-900">
      {sidebarOpen ? (
        <aside className="absolute inset-y-0 left-0 z-40 flex w-[272px] shrink-0 flex-col border-r border-slate-200/80 bg-[#eef2f6] shadow-lg md:relative md:inset-auto md:shadow-none">
          <div className="flex items-center justify-between px-3 pt-3">
            <button
              className="flex flex-1 items-center gap-2.5 rounded-xl px-2.5 py-2 text-left text-sm font-semibold text-slate-800 hover:bg-white/70"
              onClick={() => navigate("/")}
            >
              <img src="/favicon.svg?v=3" alt="" className="size-7 rounded-lg" />
              Aster Studio
            </button>
            <button
              aria-label="收起侧栏"
              className="grid size-8 place-items-center rounded-lg text-slate-500 hover:bg-white/70 hover:text-slate-900"
              onClick={() => setSidebarOpen(false)}
            >
              <X className="size-4" />
            </button>
          </div>

          <div className="px-3 pb-3 pt-3">
            <button
              className="flex w-full items-center gap-2 rounded-xl bg-white px-3 py-2.5 text-sm font-medium shadow-[0_1px_2px_rgba(15,23,42,0.06)] ring-1 ring-slate-200/80 hover:bg-slate-50"
              onClick={() => navigate("/")}
            >
              <MessageSquarePlus className="size-4" />
              新聊天
              <Plus className="ml-auto size-4 text-slate-400" />
            </button>
          </div>

          <div className="flex items-center justify-between px-5 pb-1 text-[11px] font-medium text-slate-500">
            <span>最近会话</span>
            <span>{conversations.length}</span>
          </div>
          <div className="min-h-0 flex-1 space-y-0.5 overflow-y-auto px-2 py-1">
            {orderedConversations.map((conversation) => {
              const active = location.pathname === "/" && selectedId === conversation.id;
              const running = activeRunByConversation.has(conversation.id);
              return (
                <div key={conversation.id} className="group relative">
                  <button
                    className={`w-full rounded-lg px-3 py-2 pr-8 text-left text-[13px] transition-colors ${
                      active ? "bg-slate-900 text-white" : "text-slate-700 hover:bg-white/75"
                    }`}
                    onClick={() => {
                      navigate(`/?conversationId=${encodeURIComponent(conversation.id)}`);
                      if (window.matchMedia("(max-width: 767px)").matches) setSidebarOpen(false);
                    }}
                  >
                    <div className="flex min-w-0 items-center gap-1.5 font-medium">
                      {running ? (
                        <LoaderCircle
                          aria-label="正在执行"
                          className={`size-3.5 shrink-0 animate-spin ${active ? "text-blue-200" : "text-blue-500"}`}
                        />
                      ) : null}
                      <span className="truncate">{conversation.title || "新会话"}</span>
                    </div>
                    <div className={`mt-0.5 truncate text-[11px] ${active ? "text-slate-300" : "text-slate-400"}`}>
                      {conversation.messageCount} 条消息
                    </div>
                  </button>
                  <button
                    aria-label={`删除 ${conversation.title}`}
                    className={`absolute right-2 top-2.5 grid size-7 place-items-center rounded-md opacity-0 transition group-hover:opacity-100 ${
                      active ? "text-slate-300 hover:bg-white/15" : "text-slate-400 hover:bg-slate-200 hover:text-slate-700"
                    }`}
                    onClick={() => setDeleteTarget(conversation)}
                  >
                    <Trash2 className="size-3.5" />
                  </button>
                </div>
              );
            })}
            {conversations.length === 0 ? (
              <div className="px-3 py-8 text-center text-xs leading-5 text-slate-400">
                发送第一条消息后，会话会出现在这里。
              </div>
            ) : null}
          </div>

          <div ref={settingsRef} className="relative border-t border-slate-200/80 p-2">
            {settingsOpen ? (
              <div className="absolute bottom-14 left-2 right-2 max-h-[70vh] overflow-y-auto rounded-xl border border-slate-200 bg-white p-1.5 shadow-xl shadow-slate-900/10">
                {settings.map(({ to, label, icon: Icon }) => (
                  <Link
                    key={to}
                    to={to}
                    className="flex items-center gap-2.5 rounded-lg px-2.5 py-2 text-[13px] text-slate-700 hover:bg-slate-100"
                    onClick={() => setSettingsOpen(false)}
                  >
                    <Icon className="size-4 text-slate-500" />
                    {label}
                    <ChevronRight className="ml-auto size-3.5 text-slate-300" />
                  </Link>
                ))}
                <Link
                  to="/conversations"
                  className="flex items-center gap-2.5 rounded-lg px-2.5 py-2 text-[13px] text-slate-700 hover:bg-slate-100"
                  onClick={() => setSettingsOpen(false)}
                >
                  <MoreHorizontal className="size-4 text-slate-500" />
                  全部会话
                </Link>
              </div>
            ) : null}
            <button
              className="flex w-full items-center gap-2.5 rounded-xl px-3 py-2.5 text-sm font-medium text-slate-700 hover:bg-white/70"
              onClick={() => setSettingsOpen((open) => !open)}
            >
              <Settings2 className="size-4" />
              设置
              {selectedId ? <span className="ml-auto size-1.5 rounded-full bg-blue-500" /> : null}
            </button>
          </div>
        </aside>
      ) : (
        <button
          aria-label="展开侧栏"
          className="absolute left-3 top-3 z-30 grid size-9 place-items-center rounded-xl border border-slate-200 bg-white text-slate-600 shadow-sm"
          onClick={() => setSidebarOpen(true)}
        >
          <MoreHorizontal className="size-4" />
        </button>
      )}

      <ConfirmDialog
        open={Boolean(deleteTarget)}
        title="删除这个会话？"
        description={deleteTarget ? `“${deleteTarget.title || "新会话"}”及其中的消息将被移除。` : undefined}
        confirmLabel="删除会话"
        destructive
        onOpenChange={(open) => !open && setDeleteTarget(null)}
        onConfirm={async () => {
          if (deleteTarget) await deleteConversation(deleteTarget.id);
          setDeleteTarget(null);
        }}
      />

      <main className="relative min-w-0 flex-1 overflow-hidden">
        <Suspense fallback={<div className="p-6 text-sm text-slate-500">加载中…</div>}><Routes>
          <Route path="/" element={<ChatView />} />
          <Route path="/conversations" element={<ConversationsView />} />
          <Route path="/runs" element={<RunsView />} />
          <Route path="/plans" element={<PlansView />} />
          <Route path="/agents" element={<AgentsView />} />
          <Route path="/models" element={<ModelsView />} />
          <Route path="/tools" element={<ToolsView />} />
          <Route path="/mcp" element={<McpView />} />
          <Route path="/skills" element={<SkillsView />} />
          <Route path="/memories" element={<MemoriesView />} />
          <Route path="/workspaces" element={<WorkspacesView />} />
          <Route path="/teams" element={<TeamsView />} />
          <Route path="/metrics" element={<MetricsView />} />
        </Routes></Suspense>
      </main>
    </div>
  );
}
