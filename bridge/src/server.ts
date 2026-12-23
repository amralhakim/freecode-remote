import express from "express";
import { createRequire } from "node:module";
import { WebSocket, WebSocketServer } from "ws";
import * as pty from "node-pty";
import { parse } from "dotenv";
import qr from "qrcode-terminal";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { execFile, spawn } from "node:child_process";
import { randomBytes, randomUUID, timingSafeEqual } from "node:crypto";
import { isIPv4 } from "node:net";
import { stripVTControlCharacters } from "node:util";
import { DatabaseSync } from "node:sqlite";
import type { IncomingMessage } from "node:http";

const env = fs.existsSync(".env") ? fs.readFileSync(".env", "utf8") : "";
const config = parse(env);
const host = config.HOST || "127.0.0.1",
  port = Number(config.PORT || 8787);
const tail = (ip: string) =>
  /^100\./.test(ip) && +ip.split(".")[1] >= 64 && +ip.split(".")[1] <= 127;
if (
  !isIPv4(host) ||
  !(tail(host) || host === "127.0.0.1") ||
  !Number.isInteger(port) ||
  port < 1 ||
  port > 65535
)
  throw Error("Use loopback or a Tailscale IPv4 address and valid port");
const token = config.BRIDGE_TOKEN || randomBytes(32).toString("base64url");
if (!config.BRIDGE_TOKEN)
  fs.writeFileSync(
    ".env",
    env.replace(/^\s*BRIDGE_TOKEN\s*=.*$/gm, "").trimEnd() +
      "\r\nBRIDGE_TOKEN=" +
      token +
      "\r\n",
    { mode: 0o600 },
  );
if (!/^[\w.-]{32,256}$/.test(token))
  throw Error("Use a random URL-safe token (32–256 characters)");
function authorized(req: IncomingMessage, query?: string | null) {
  const header = req.headers.authorization;
  const value = Buffer.from(
    header?.startsWith("Bearer ") ? header.slice(7) : query || "",
  );
  return (
    !req.headers.origin &&
    value.length === token.length &&
    timingSafeEqual(Buffer.from(token), value)
  );
}
const app = express();
app.disable("x-powered-by");
app.use((req, res, next) => {
  res.set("Cache-Control", "no-store");
  if (!authorized(req)) return void res.sendStatus(401);
  next();
});
app.use(express.json({ limit: "16kb" }));
type Project = {
  id: string;
  name: string;
  path: string;
  notes?: string;
  source?: "manual" | "freecode";
  sessionId?: string;
  lastActivityAt?: string;
  chats?: ChatSummary[];
};
type ChatSummary = {
  id: string;
  title: string;
  lastActivityAt: string;
};
type SyncedData = {
  projects: Project[];
  conversations: Array<
    ChatSummary & { projectId: string; projectName: string; directory: string }
  >;
};
function normalizeDir(dir: string) {
  return path.resolve(dir).replace(/[\\/]+$/, "").toLowerCase();
}
function readJsonFile<T>(file: string, fallback: T): T {
  try {
    return JSON.parse(fs.readFileSync(file, "utf8")) as T;
  } catch {
    return fallback;
  }
}
function loadManualProjects(): Project[] {
  const raw = readJsonFile<unknown>("projects.json", []);
  if (!Array.isArray(raw)) return [];
  return raw
    .filter(
      (p): p is Project =>
        !!p &&
        typeof p === "object" &&
        typeof (p as Project).id === "string" &&
        typeof (p as Project).name === "string" &&
        typeof (p as Project).path === "string",
    )
    .map((p) => ({ ...p, source: "manual" as const }));
}
function save(next: Project[]) {
  const clean = next.map(({ id, name, path: dir, notes }) => ({
    id,
    name,
    path: dir,
    ...(notes !== undefined ? { notes } : {}),
  }));
  fs.writeFileSync("projects.tmp", JSON.stringify(clean, null, 2));
  fs.renameSync("projects.tmp", "projects.json");
}
function valid(dir: unknown): dir is string {
  return (
    typeof dir === "string" &&
    /^[a-z]:[\\/]/i.test(dir) &&
    !!fs.statSync(dir, { throwIfNoEntry: false })?.isDirectory()
  );
}
const freecodeRecentDir =
  process.env.FREECODE_RECENT_DIR ||
  config.FREECODE_RECENT_DIR ||
  path.join(os.homedir(), ".freecode", "native", "desktop", "recent-projects");
function loadFreecodeSync(): SyncedData {
  const projects: Project[] = [];
  const conversations: SyncedData["conversations"] = [];
  if (!fs.existsSync(freecodeRecentDir)) return { projects, conversations };

  const titleById = new Map<string, string>();
  const timeById = new Map<string, number>();
  const seenProjectDirs = new Map<string, Project>();

  let entries: fs.Dirent[] = [];
  try {
    entries = fs.readdirSync(freecodeRecentDir, { withFileTypes: true });
  } catch {
    return { projects, conversations };
  }

  for (const entry of entries) {
    if (!entry.isFile() || !entry.name.endsWith(".json")) continue;
    const rows = readJsonFile<unknown[]>(
      path.join(freecodeRecentDir, entry.name),
      [],
    );
    if (!Array.isArray(rows)) continue;
    for (const row of rows) {
      if (!row || typeof row !== "object") continue;
      const r = row as Record<string, any>;
      const dir = r?.location?.directory;
      const id = typeof r.id === "string" ? r.id : "";
      if (!id || r.archived || !valid(dir)) continue;
      const resolved = path.resolve(dir);
      const title =
        typeof r.title === "string" && r.title.trim()
          ? r.title.trim()
          : path.basename(resolved) || resolved;
      const ts = Math.max(
        Number(r.lastPromptAt) || 0,
        Number(r.openedAt) || 0,
        Number(r.createdAt) || 0,
      );
      if (!titleById.has(id) || ts >= (timeById.get(id) || 0)) {
        titleById.set(id, title);
        timeById.set(id, ts);
      }
      const key = normalizeDir(resolved);
      const existing = seenProjectDirs.get(key);
      if (!existing || ts > (existing.lastActivityAt ? Date.parse(existing.lastActivityAt) : 0)) {
        seenProjectDirs.set(key, {
          id,
          name: title,
          path: resolved,
          source: "freecode",
          lastActivityAt: ts ? new Date(ts).toISOString() : undefined,
          chats: [],
        });
      }
    }
  }

  const chatsDir = path.join(freecodeRecentDir, "chats");
  if (fs.existsSync(chatsDir)) {
    let chatEntries: fs.Dirent[] = [];
    try {
      chatEntries = fs.readdirSync(chatsDir, { withFileTypes: true });
    } catch {}
    for (const entry of chatEntries) {
      if (!entry.isFile() || !entry.name.endsWith(".json")) continue;
      const rows = readJsonFile<unknown[]>(path.join(chatsDir, entry.name), []);
      if (!Array.isArray(rows)) continue;
      for (const row of rows) {
        if (!row || typeof row !== "object") continue;
        const r = row as Record<string, any>;
        const proj = r.project;
        if (!proj || typeof proj !== "object" || r.rootArchived || proj.archived)
          continue;
        const dir = proj?.location?.directory;
        if (!valid(dir)) continue;
        const resolved = path.resolve(dir);
        const key = normalizeDir(resolved);
        const projId = typeof proj.id === "string" ? proj.id : "";
        let target = seenProjectDirs.get(key);
        const fallbackTitle =
          (projId && titleById.get(projId)) ||
          (typeof proj.title === "string" && proj.title.trim()) ||
          path.basename(resolved) ||
          resolved;
        if (!target) {
          target = {
            id: projId || "fc_" + normalizeDir(resolved),
            name: fallbackTitle,
            path: resolved,
            source: "freecode",
            chats: [],
          };
          seenProjectDirs.set(key, target);
        }
        const rawChats = Array.isArray(r.chats) ? r.chats : [];
        for (const ch of rawChats) {
          if (!ch || typeof ch !== "object" || ch.archived) continue;
          const c = ch as Record<string, any>;
          if (typeof c.id !== "string" || !/^[A-Za-z0-9_-]{8,128}$/.test(c.id))
            continue;
          const ts = Number(c.lastActivityAt) || 0;
          const iso = ts ? new Date(ts).toISOString() : "";
          const chatTitle =
            typeof c.title === "string" && c.title.trim()
              ? c.title.trim()
              : target.name;
          if (!target.chats!.some((x) => x.id === c.id)) {
            target.chats!.push({ id: c.id, title: chatTitle, lastActivityAt: iso });
          }
          conversations.push({
            id: c.id,
            title: chatTitle,
            projectId: target.id,
            projectName: target.name,
            directory: resolved,
            lastActivityAt: iso,
          });
        }
      }
    }
  }

  for (const p of seenProjectDirs.values()) {
    p.chats!.sort((a, b) =>
      (b.lastActivityAt || "").localeCompare(a.lastActivityAt || ""),
    );
    const latest = p.chats![0];
    if (latest) {
      p.sessionId = latest.id;
      if (!p.notes) p.notes = latest.title;
      if (
        !p.lastActivityAt ||
        (latest.lastActivityAt && latest.lastActivityAt > p.lastActivityAt)
      ) {
        p.lastActivityAt = latest.lastActivityAt;
      }
    }
    projects.push(p);
  }
  projects.sort((a, b) =>
    (b.lastActivityAt || "").localeCompare(a.lastActivityAt || ""),
  );
  conversations.sort((a, b) =>
    (b.lastActivityAt || "").localeCompare(a.lastActivityAt || ""),
  );
  return { projects, conversations };
}
function listProjects(): Project[] {
  const manual = loadManualProjects();
  const synced = loadFreecodeSync().projects;
  const byDir = new Map<string, Project>();
  for (const m of manual) byDir.set(normalizeDir(m.path), m);
  const merged = [...manual];
  for (const s of synced) {
    const key = normalizeDir(s.path);
    const existing = byDir.get(key);
    if (existing) {
      // Enrich manual preset with synced chats if missing
      if (!existing.chats?.length && s.chats?.length) existing.chats = s.chats;
      if (!existing.sessionId && s.sessionId) existing.sessionId = s.sessionId;
      if (!existing.lastActivityAt && s.lastActivityAt)
        existing.lastActivityAt = s.lastActivityAt;
    } else {
      merged.push(s);
    }
  }
  return merged;
}
const freecodeDbPath =
  process.env.FREECODE_DB_PATH ||
  config.FREECODE_DB_PATH ||
  path.join(os.homedir(), ".freecode", "native", "data", "opencode", "opencode.db");
const freecodeModelCachePath =
  process.env.FREECODE_MODEL_CACHE ||
  config.FREECODE_MODEL_CACHE ||
  path.join(os.homedir(), ".freecode", "native", "desktop", "harness-model-cache.json");
type ModelEntry = {
  id: string;
  label: string;
  provider: string;
  context?: number;
  efforts?: string[];
  defaultEffort?: string;
};
function loadFreecodeModels(): ModelEntry[] {
  const defaults: ModelEntry[] = [
    { id: "free", label: "FreeCode Free", provider: "freecode", context: 128000 },
    { id: "muse-ember", label: "Muse Ember", provider: "freecode", context: 200000 },
  ];
  const seen = new Set(defaults.map((m) => m.id));
  const out = [...defaults];
  if (!fs.existsSync(freecodeModelCachePath)) return out;
  const raw = readJsonFile<Record<string, any>>(freecodeModelCachePath, {});
  const users = raw?.users && typeof raw.users === "object" ? Object.values(raw.users) : [];
  for (const user of users) {
    if (!user || typeof user !== "object") continue;
    for (const [harness, entry] of Object.entries(user as Record<string, any>)) {
      const models = Array.isArray(entry?.models) ? entry.models : [];
      for (const m of models) {
        if (!m || typeof m.id !== "string" || seen.has(m.id)) continue;
        if (mapModelArg(m.id) === "freecode/free") continue;
        seen.add(m.id);
        const provider = m.id.includes("claude")
          ? "anthropic"
          : m.id.includes("gemini")
            ? "google"
            : m.id.includes("gpt") || harness.startsWith("codex")
              ? "openai"
              : m.id.includes("deepseek")
                ? "deepseek"
                : "freecode";
        out.push({
          id: m.id,
          label: typeof m.label === "string" && m.label.trim() ? m.label.trim() : m.id,
          provider,
          context: typeof m.context === "number" ? m.context : undefined,
          efforts: Array.isArray(m.efforts)
            ? m.efforts.filter((e: unknown) => typeof e === "string")
            : undefined,
          defaultEffort:
            typeof m.defaultEffort === "string" ? m.defaultEffort : undefined,
        });
      }
    }
  }
  return out;
}
type ChatMessage = {
  id: string;
  role: "user" | "assistant";
  text: string;
  model?: string;
  time: number;
  tools: Array<{ name: string; status: string; summary: string; output?: string }>;
};
function loadConversationMessages(sessionId: string): ChatMessage[] {
  if (!/^[A-Za-z0-9_-]{8,128}$/.test(sessionId) || !fs.existsSync(freecodeDbPath))
    return [];
  let db: DatabaseSync | null = null;
  try {
    db = new DatabaseSync(freecodeDbPath, { readOnly: true });
    const msgs = db
      .prepare(
        "SELECT id, type, data, time_created FROM session_message WHERE session_id = ? AND type IN ('user','assistant') ORDER BY seq DESC LIMIT 200",
      )
      .all(sessionId).reverse() as Array<{
      id: string;
      type: string;
      data: string;
      time_created: number;
    }>;
    const parts = db
      .prepare(
        "SELECT message_id, type, data FROM session_part WHERE session_id = ? ORDER BY ordinal ASC",
      )
      .all(sessionId) as Array<{
      message_id: string;
      type: string;
      data: string;
    }>;
    const partsByMsg = new Map<string, typeof parts>();
    for (const p of parts) {
      const list = partsByMsg.get(p.message_id) || [];
      list.push(p);
      partsByMsg.set(p.message_id, list);
    }
    const out: ChatMessage[] = [];
    for (const m of msgs) {
      const meta = (() => {
        try {
          return JSON.parse(m.data || "{}");
        } catch {
          return {};
        }
      })();
      if (m.type === "user") {
        const text = typeof meta.text === "string" ? meta.text.trim() : "";
        if (text)
          out.push({
            id: m.id,
            role: "user",
            text,
            time: Number(m.time_created) || 0,
            tools: [],
          });
      } else {
        const textChunks: string[] = [];
        const tools: ChatMessage["tools"] = [];
        for (const p of partsByMsg.get(m.id) || []) {
          let d: Record<string, any> = {};
          try {
            d = JSON.parse(p.data || "{}");
          } catch {
            continue;
          }
          if (p.type === "text" && typeof d.text === "string" && d.text.trim()) {
            textChunks.push(d.text.trim());
          } else if (p.type === "tool") {
            const name = typeof d.name === "string" ? d.name : "tool";
            const status =
              typeof d.state?.status === "string" ? d.state.status : "done";
            const input = d.state?.input || {};
            const summary = String(
              input.url ||
                input.command ||
                input.file_path ||
                input.path ||
                input.query ||
                (Array.isArray(input.questions)
                  ? input.questions[0]?.header || ""
                  : "") ||
                "",
            )
              .replace(/\s+/g, " ")
              .trim()
              .slice(0, 120);
            const rawOut =
              Array.isArray(d.state?.content) && d.state.content[0]?.text
                ? String(d.state.content[0].text)
                : typeof d.state?.output === "string"
                  ? d.state.output
                  : "";
            const output = rawOut.trim().slice(0, 800);
            tools.push({ name, status, summary, ...(output ? { output } : {}) });
          }
        }
        const text = textChunks.join("\n\n").trim();
        if (text || tools.length) {
          out.push({
            id: m.id,
            role: "assistant",
            text,
            model: typeof meta.model?.id === "string" ? meta.model.id : undefined,
            time: Number(m.time_created) || 0,
            tools,
          });
        }
      }
    }
    return out;
  } catch {
    return [];
  } finally {
    try {
      db?.close();
    } catch {}
  }
}
app.get("/api/projects", (_, res) => res.json(listProjects()));
app.get("/api/conversations", (_, res) =>
  res.json(loadFreecodeSync().conversations),
);
const opencodeEnginePath =
  process.env.OPENCODE_ENGINE_PATH ||
  config.OPENCODE_ENGINE_PATH ||
  path.join(
    process.env.LOCALAPPDATA || path.join(os.homedir(), "AppData", "Local"),
    "Programs",
    "freecode",
    "resources",
    "engine",
    "opencode.exe",
  );
function mapModelArg(modelId?: string): string {
  const id = (modelId || "free").trim();
  if (id === "muse-ember" || id === "free") return "freecode/" + id;
  if (/^(freecode|google|openrouter|nano-gpt|nvidia|minirouter|opencode|siliconflow)\//.test(id))
    return id;
  return "freecode/free";
}
function runGuiMessage(
  sessionId: string,
  cwd: string,
  message: string,
  model?: string,
): Promise<{ ok: boolean; reply: string; tools: Array<{ name: string; status: string; summary: string }>; error?: string }> {
  return new Promise((resolve) => {
    if (!fs.existsSync(opencodeEnginePath)) {
      return resolve({ ok: false, reply: "", tools: [], error: "FreeCode engine not found on PC" });
    }
    const args = [
      "run",
      "--standalone",
      "--session",
      sessionId,
      "--format",
      "json",
      "--model",
      mapModelArg(model),
      "--",
      message,
    ];
    const env = {
      ...process.env,
      XDG_DATA_HOME: path.join(os.homedir(), ".freecode", "native", "data"),
      XDG_CONFIG_HOME: path.join(os.homedir(), ".freecode", "native", "desktop", "config"),
      XDG_CACHE_HOME: path.join(os.homedir(), ".freecode", "native", "desktop", "cache"),
    };
    Reflect.deleteProperty(env, "BRIDGE_TOKEN");
    const child = spawn(opencodeEnginePath, args, {
      cwd: valid(cwd) ? cwd : os.homedir(),
      env,
      windowsHide: true,
      stdio: ["ignore", "pipe", "pipe"],
    });
    let stdout = "";
    let stderr = "";
    const timer = setTimeout(() => {
      try {
        child.kill();
      } catch {}
    }, 90000);
    child.stdout.on("data", (d) => (stdout += d.toString()));
    child.stderr.on("data", (d) => (stderr += d.toString()));
    child.on("error", (err) => {
      clearTimeout(timer);
      resolve({ ok: false, reply: "", tools: [], error: err.message });
    });
    child.on("close", (code) => {
      clearTimeout(timer);
      const texts: string[] = [];
      const tools: Array<{ name: string; status: string; summary: string }> = [];
      for (const line of stdout.split(/\r?\n/)) {
        if (!line.trim().startsWith("{")) continue;
        try {
          const ev = JSON.parse(line);
          if (ev.type === "text" && typeof ev.part?.text === "string") {
            texts.push(ev.part.text);
          } else if (ev.type === "tool_use" || ev.part?.type === "tool") {
            const p = ev.part || {};
            tools.push({
              name: String(p.tool || p.name || "tool"),
              status: String(p.state?.status || "completed"),
              summary: String(p.state?.input?.command || p.state?.input?.path || p.state?.input?.url || "").slice(0, 120),
            });
          }
        } catch {}
      }
      const reply = texts.join("\n\n").trim();
      if (reply || code === 0) {
        resolve({ ok: true, reply, tools });
      } else {
        resolve({
          ok: false,
          reply: "",
          tools,
          error: (stderr.trim() || `Engine exited with code ${code}`).slice(0, 240),
        });
      }
    });
  });
}
app.get("/api/models", (_, res) => res.json(loadFreecodeModels()));
app.get("/api/conversations/:id/messages", (req, res) => {
  if (!/^[A-Za-z0-9_-]{8,128}$/.test(req.params.id))
    return void res.sendStatus(400);
  res.json(loadConversationMessages(req.params.id));
});
app.post("/api/conversations/:id/send", async (req, res) => {
  const sessionId = req.params.id;
  if (!/^[A-Za-z0-9_-]{8,128}$/.test(sessionId))
    return void res.sendStatus(400);
  const { message, model, projectId } = req.body || {};
  if (typeof message !== "string" || !message.trim() || message.length > 32000)
    return void res.sendStatus(400);
  const text = message.trim();
  const convo = loadFreecodeSync().conversations.find((c) => c.id === sessionId);
  const proj = projectId
    ? listProjects().find((p) => p.id === projectId)
    : undefined;
  const cwd = convo?.directory || proj?.path || os.homedir();
  const chosen = typeof model === "string" ? model : undefined;
  const time = Date.now();
  const result = await runGuiMessage(sessionId, cwd, text, chosen);
  if (!result.ok) return void res.status(502).json({ error: result.error });
  res.json({
    userMessage: { id: "gui_u_" + randomUUID(), role: "user", text, time, tools: [] },
    assistantMessage: {
      id: "gui_a_" + randomUUID(),
      role: "assistant",
      text: result.reply,
      model: mapModelArg(chosen).replace(/^freecode\//, ""),
      time: Date.now(),
      tools: result.tools,
    },
  });
});
app.post("/api/projects", (req, res) => {
  const { name, path: dir, notes } = req.body || {};
  if (
    !valid(dir) ||
    typeof name !== "string" ||
    !name.trim() ||
    (notes != null && typeof notes !== "string")
  )
    return void res.sendStatus(400);
  const item: Project = {
    id: randomUUID(),
    name: name.trim(),
    path: path.resolve(dir),
    notes,
  };
  save([...loadManualProjects(), item]);
  res.status(201).json({ ...item, source: "manual" });
});
app.delete("/api/projects/:id", (req, res) => {
  const manual = loadManualProjects();
  const next = manual.filter((p) => p.id !== req.params.id);
  if (next.length === manual.length) {
    const synced = loadFreecodeSync().projects.some((p) => p.id === req.params.id);
    return void res.sendStatus(synced ? 409 : 404);
  }
  save(next);
  res.sendStatus(204);
});

const system = path.join(process.env.SystemRoot || "C:\\Windows", "System32");
let version = "Checking";
execFile(
  path.join(system, "cmd.exe"),
  ["/d", "/c", "freecode.cmd --version"],
  { cwd: system, windowsHide: true, timeout: 15000 },
  (err, out) => {
    version = err
      ? "Unavailable"
      : stripVTControlCharacters(out).trim().slice(0, 512);
  },
);
const now = () => new Date().toISOString();
function dimensions(b: any) {
  const { cols, rows } = b || {};
  return (
    Number.isInteger(cols) &&
    cols >= 20 &&
    cols <= 400 &&
    Number.isInteger(rows) &&
    rows >= 5 &&
    rows <= 200
  );
}
function send(ws: WebSocket, frame: object) {
  if (ws.bufferedAmount > 1048576) return ws.terminate();
  if (ws.readyState === WebSocket.OPEN) ws.send(JSON.stringify(frame));
}
class Session {
  id = randomUUID();
  clients = new Set<WebSocket>();
  history = "";
  preview = "";
  startedAt = now();
  activity = this.startedAt;
  exitCode: number | null = null;
  stopping = false;
  term: pty.IPty;
  constructor(
    public cwd: string,
    public projectName: string,
    auto: boolean,
    public cols: number,
    public rows: number,
    freecodeSessionId?: string,
  ) {
    const env = { ...process.env, TERM: "xterm-256color" };
    Reflect.deleteProperty(env, "BRIDGE_TOKEN");
    const cmdSuffix = freecodeSessionId ? ` -s '${freecodeSessionId}'` : "";
    this.term = pty.spawn(
      path.join(system, "WindowsPowerShell", "v1.0", "powershell.exe"),
      [
        "-NoLogo",
        "-NoProfile",
        ...(auto
          ? [
              "-NoExit",
              "-Command",
              "& (Get-Command freecode.cmd -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source" +
                cmdSuffix,
            ]
          : []),
      ],
      { cwd, env, cols, rows, name: "xterm-256color", useConptyDll: true },
    );
    this.term.onData((data) => {
      this.activity = now();
      this.history += data;
      if (
        this.history.length > 51200 &&
        Buffer.byteLength(this.history) > 204800
      ) {
        const bytes = Buffer.from(this.history);
        let i = bytes.length - 204800;
        while ((bytes[i] & 192) === 128) i++;
        this.history = bytes.subarray(i).toString();
      }
      const cleaned = stripVTControlCharacters(
        this.history
          .slice(-4096)
          .replace(/\u001b\][^\u0007\u001b]*(?:\u0007|\u001b\\|$)/g, ""),
      )
        .replace(/^.*powershell\.exe\u001b?\\?/i, "")
        .replace(/\r/g, "\n")
        .split("\n")
        .map((l) => l.trim())
        .filter(Boolean);
      this.preview = (cleaned[cleaned.length - 1] || "").slice(-160);
      this.broadcast({ type: "output", data });
    });
    this.term.onExit(({ exitCode }) => {
      this.exitCode = exitCode;
      this.activity = now();
      this.broadcast(this.state());
      setTimeout(() => sessions.delete(this.id), 600000).unref();
    });
  }
  state() {
    return {
      type: "state",
      status: this.exitCode === null ? "running" : "exited",
      exitCode: this.exitCode,
      cols: this.cols,
      rows: this.rows,
    };
  }
  info() {
    return {
      ...this.state(),
      id: this.id,
      cwd: this.cwd,
      projectName: this.projectName,
      startedAt: this.startedAt,
      lastActivityAt: this.activity,
      lastOutputPreview: this.preview,
      loginRequired: this.history.includes("Run freecode login"),
    };
  }
  broadcast(frame: object) {
    this.clients.forEach((ws) => send(ws, frame));
  }
  resize(b: any) {
    if (!dimensions(b) || this.exitCode !== null || this.stopping) return false;
    this.term.resize(b.cols, b.rows);
    this.cols = b.cols;
    this.rows = b.rows;
    this.broadcast(this.state());
    return true;
  }
  stop() {
    if (this.stopping || this.exitCode !== null) return;
    this.stopping = true;
    this.term.write("\x03");
    setTimeout(() => {
      if (this.exitCode === null) this.term.kill();
    }, 800);
  }
}
const sessions = new Map<string, Session>();
const active = () =>
  Array.from(sessions.values()).filter((s) => s.exitCode === null);
app.get("/api/health", (_, res) =>
  res.json({
    status: "ok",
    hostname: os.hostname(),
    uptime: process.uptime(),
    activeSessions: active().length,
    freecodeVersion: version,
  }),
);
app.get("/api/sessions", (_, res) => res.json(active().map((s) => s.info())));
app.post("/api/sessions", (req, res) => {
  const {
    projectId,
    cwd,
    autoStartFreecode = true,
    freecodeSessionId,
    cols = 100,
    rows = 32,
  } = req.body || {};
  const project = listProjects().find((p) => p.id === projectId);
  const dir = projectId ? project?.path : cwd;
  const validSessionId =
    freecodeSessionId === undefined
      ? undefined
      : typeof freecodeSessionId === "string" &&
          /^[A-Za-z0-9_-]{8,128}$/.test(freecodeSessionId)
        ? freecodeSessionId
        : null;
  if (
    !valid(dir) ||
    !dimensions({ cols, rows }) ||
    typeof autoStartFreecode !== "boolean" ||
    validSessionId === null
  )
    return void res.sendStatus(400);
  if (active().length >= 16) return void res.sendStatus(429);
  const s = new Session(
    dir,
    project?.name || path.basename(dir) || dir,
    autoStartFreecode,
    cols,
    rows,
    validSessionId,
  );
  sessions.set(s.id, s);
  res.status(201).json(s.info());
});
app.delete("/api/sessions/:id", (req, res) => {
  const s = sessions.get(req.params.id);
  if (!s) return void res.sendStatus(404);
  s.stop();
  res.sendStatus(202);
});
app.post("/api/sessions/:id/resize", (req, res) => {
  const s = sessions.get(req.params.id);
  res.sendStatus(!s ? 404 : s.resize(req.body) ? 204 : 400);
});
app.use(((err, req, res, next) => {
  res.sendStatus(err.status || 500);
}) as express.ErrorRequestHandler);
const server = app.listen(port, host, () => {
  if (process.argv.includes("--desktop")) {
    const QR = createRequire(import.meta.url)("qrcode-terminal/vendor/QRCode");
    const matrix = new QR(-1, 0); // medium error correction
    matrix.addData(JSON.stringify({ host, port, token }));
    matrix.make();
    console.log("READY " + matrix.modules.map((r: boolean[]) =>
      r.map(v => v ? "1" : "0").join("")).join("/"));
    return;
  }
  const ip = Object.values(os.networkInterfaces())
    .flat()
    .find((i) => i && tail(i.address))?.address;
  console.log(
    "Tailscale:",
    ip || "not detected",
    "\nListening:",
    host,
    port,
    "\nBearer token:",
    token,
  );
  if (!tail(host))
    console.warn(
      "Loopback only. Set HOST in .env and restart before pairing a phone.",
    );
  qr.generate(JSON.stringify({ host, port, token }), { small: true });
});
const wss = new WebSocketServer({ noServer: true, maxPayload: 262144 });
server.on("upgrade", (req, socket, head) => {
  const reject = (code: string) =>
    socket.end("HTTP/1.1 " + code + "\r\nConnection: close\r\n\r\n");
  let url: URL;
  try {
    url = new URL(req.url!, "http://localhost");
  } catch {
    return void reject("400 Bad Request");
  }
  if (!authorized(req, url.searchParams.get("token")))
    return void reject("401 Unauthorized");
  const s = sessions.get(
    /^\/ws\/sessions\/([^/]+)$/.exec(url.pathname)?.[1] || "",
  );
  if (!s) return void reject("404 Not Found");
  wss.handleUpgrade(req, socket, head, (ws) => {
    s.clients.add(ws);
    send(ws, { type: "history", data: s.history });
    send(ws, s.state());
    let alive = true;
    const timer = setInterval(() => {
      if (!alive) return ws.terminate();
      alive = false;
      send(ws, { type: "ping" });
    }, 20000);
    ws.on("close", () => {
      clearInterval(timer);
      s.clients.delete(ws);
    });
    ws.on("error", () => ws.terminate());
    ws.on("message", (raw, binary) => {
      try {
        if (binary) throw Error();
        const b = JSON.parse(raw.toString());
        if (b.type === "pong") alive = true;
        else if (b.type === "resize" && s.resize(b)) return;
        else if (
          b.type === "input" &&
          typeof b.data === "string" &&
          s.exitCode === null &&
          !s.stopping
        ) {
          s.activity = now();
          s.term.write(b.data.replace(/\r\n?/g, "\n").replace(/\n/g, "\r"));
        } else ws.close(1008, "Invalid frame");
      } catch {
        ws.close(1007, "Bad message");
      }
    });
  });
});
let closing = false;
function shutdown() {
  if (closing) return;
  closing = true;
  server.close();
  wss.clients.forEach((ws) => ws.terminate());
  active().forEach((s) => s.stop());
  setTimeout(() => process.exit(), 1400);
}
process.on("SIGINT", shutdown);
if (process.argv.includes("--desktop")) {
  process.stdin.on("end", shutdown);
  process.stdin.on("data", shutdown);
  process.stdin.resume();
}
