// GPT, Gemini and Claude through the user's own signed-in CLIs:
// Codex (ChatGPT login) and Antigravity (Google login). Both run read-only.
// These turns are not in Freecode's database, so the bridge keeps them itself.
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { execFile, spawn } from "node:child_process";
import { randomUUID } from "node:crypto";

export type ModelEntry = {
  id: string;
  label: string;
  provider: string;
  context?: number;
  efforts?: string[];
  defaultEffort?: string;
};

export type ChatMessage = {
  id: string;
  role: "user" | "assistant";
  text: string;
  model?: string;
  time: number;
  tools: Array<{ name: string; status: string; summary: string; output?: string }>;
};

type Family = "codex" | "agy";
type Route = { family: Family; entry: ModelEntry };

const EFFORTS = ["low", "medium", "high", "xhigh"];
const TIMEOUT_MS = 180000;
const CONTEXT_CHARS = 12000;
// Windows limits a command line to 32,767 characters.
const AGY_PROMPT_CHARS = 30000;

const localAppData =
  process.env.LOCALAPPDATA || path.join(os.homedir(), "AppData", "Local");

let settings = {
  codex: path.join(localAppData, "Programs", "OpenAI", "Codex", "bin", "codex.exe"),
  agy: path.join(localAppData, "agy", "bin", "agy.exe"),
  modelCache: "",
  stateFile: path.join(os.homedir(), ".freecode-remote", "turns.json"),
};

export function configure(next: Partial<typeof settings>) {
  settings = {
    ...settings,
    ...Object.fromEntries(Object.entries(next).filter(([, v]) => v)),
  };
}

// ---------- model lists ----------

function codexModels(): ModelEntry[] {
  if (!fs.existsSync(settings.codex)) return [];
  try {
    const raw = JSON.parse(fs.readFileSync(settings.modelCache, "utf8"));
    const out = new Map<string, ModelEntry>();
    for (const user of Object.values<any>(raw?.users || {})) {
      for (const [harness, entry] of Object.entries<any>(user || {})) {
        if (!harness.startsWith("codex")) continue;
        for (const m of entry?.models || []) {
          if (typeof m?.id !== "string" || !/^[\w.-]+$/.test(m.id)) continue;
          const efforts = (m.efforts || []).filter((e: string) => EFFORTS.includes(e));
          out.set(m.id, {
            id: m.id,
            label: String(m.label || m.id).replace(/-(?=[A-Z])/g, " "),
            provider: "openai",
            context: typeof m.context === "number" ? m.context : undefined,
            efforts,
            defaultEffort: efforts.includes(m.defaultEffort) ? m.defaultEffort : efforts[0],
          });
        }
      }
    }
    return [...out.values()];
  } catch {
    return [];
  }
}

/** Turns `agy models` output into one entry per model with its effort levels. */
export function parseAgyModels(output: string): ModelEntry[] {
  const out = new Map<string, ModelEntry>();
  for (const line of output.split(/\r?\n/)) {
    const [slug, name] = line.split("\t");
    if (!name || !/^(gemini|claude)-[\w.-]+$/.test(slug) || slug.includes("orchestrator"))
      continue;
    const effort = slug.match(/-(low|medium|high|xhigh)$/)?.[1];
    if (!effort) continue;
    const id = slug.slice(0, -effort.length - 1);
    const entry = out.get(id) || {
      id,
      label: name.replace(/\s*\([^)]*\)\s*$/, "").trim(),
      provider: id.startsWith("claude") ? "anthropic" : "google",
      efforts: [] as string[],
    };
    entry.efforts!.push(effort);
    out.set(id, entry);
  }
  return [...out.values()].map((m) => {
    const efforts = EFFORTS.filter((e) => m.efforts!.includes(e));
    return { ...m, efforts, defaultEffort: efforts.includes("medium") ? "medium" : efforts[0] };
  });
}

let agyCache: { at: number; models: Promise<ModelEntry[]> } | null = null;

function agyModels(): Promise<ModelEntry[]> {
  if (!fs.existsSync(settings.agy)) return Promise.resolve([]);
  if (agyCache && Date.now() - agyCache.at < 600000) return agyCache.models;
  const models = new Promise<ModelEntry[]>((resolve) => {
    const child = execFile(
      settings.agy,
      ["models"],
      { windowsHide: true, timeout: 20000, env: childEnv() },
      (error, stdout) => {
        const list = error ? [] : parseAgyModels(stdout);
        if (!list.length) agyCache = null; // ask again next time
        resolve(list);
      },
    );
    child.stdin?.end();
  });
  agyCache = { at: Date.now(), models };
  return models;
}

export async function accountModels(): Promise<ModelEntry[]> {
  return [...codexModels(), ...(await agyModels())];
}

export async function findRoute(modelId?: string): Promise<Route | null> {
  if (!modelId) return null;
  const gpt = codexModels().find((m) => m.id === modelId);
  if (gpt) return { family: "codex", entry: gpt };
  if (!/^(gemini|claude)-/.test(modelId)) return null;
  const other = (await agyModels()).find((m) => m.id === modelId);
  return other ? { family: "agy", entry: other } : null;
}

// ---------- stored turns ----------

type Chat = {
  threads: Partial<Record<Family, { id: string; seen: number }>>;
  messages: ChatMessage[];
};

function readState(): Record<string, Chat> {
  try {
    return JSON.parse(fs.readFileSync(settings.stateFile, "utf8"));
  } catch {
    return {};
  }
}

function writeState(state: Record<string, Chat>) {
  fs.mkdirSync(path.dirname(settings.stateFile), { recursive: true });
  const tmp = settings.stateFile + ".tmp";
  fs.writeFileSync(tmp, JSON.stringify(state));
  fs.renameSync(tmp, settings.stateFile);
}

export function storedMessages(sessionId: string): ChatMessage[] {
  return readState()[sessionId]?.messages || [];
}

/** The message, preceded by the turns this CLI thread has not seen. */
export function withContext(
  message: string,
  history: ChatMessage[],
  seen: number,
  limit: number,
): string {
  const room = Math.min(CONTEXT_CHARS, limit - message.length - 200);
  let text = "";
  for (const m of [...history].reverse()) {
    if (m.time <= seen || !m.text) continue;
    const block = `${m.role === "user" ? "User" : "Assistant"}: ${m.text}\n\n`;
    if (text.length + block.length > room) break;
    text = block + text;
  }
  return text
    ? `Earlier in this conversation (context only):\n\n${text}---\n\n${message}`
    : message;
}

// ---------- running a turn ----------

function childEnv() {
  const env = { ...process.env };
  Reflect.deleteProperty(env, "BRIDGE_TOKEN");
  return env;
}

function run(file: string, args: string[], cwd: string, input?: string) {
  return new Promise<{ code: number | null; stdout: string; stderr: string; timedOut: boolean }>(
    (resolve) => {
      const child = spawn(file, args, { cwd, env: childEnv(), windowsHide: true });
      let stdout = "";
      let stderr = "";
      let timedOut = false;
      const timer = setTimeout(() => {
        timedOut = true;
        // Also end anything the CLI started.
        execFile("taskkill", ["/pid", String(child.pid), "/t", "/f"], () => child.kill());
      }, TIMEOUT_MS);
      child.stdout.setEncoding("utf8").on("data", (d) => (stdout += d));
      child.stderr.setEncoding("utf8").on("data", (d) => (stderr += d));
      child.stdin.on("error", () => {});
      child.stdin.end(input || "");
      child.on("error", (err) => {
        clearTimeout(timer);
        resolve({ code: 1, stdout, stderr: err.message, timedOut });
      });
      child.on("close", (code) => {
        clearTimeout(timer);
        resolve({ code, stdout, stderr, timedOut });
      });
    },
  );
}

type TurnResult = {
  threadId?: string;
  reply: string;
  tools: ChatMessage["tools"];
  error?: string;
};

export function parseCodex(stdout: string): TurnResult {
  const result: TurnResult = { reply: "", tools: [] };
  const texts: string[] = [];
  for (const line of stdout.split(/\r?\n/)) {
    let ev: any;
    try {
      ev = JSON.parse(line);
    } catch {
      continue;
    }
    if (ev.type === "thread.started") result.threadId = ev.thread_id;
    else if (ev.type === "turn.failed") result.error = String(ev.error?.message || "Codex failed");
    else if (ev.type === "item.completed") {
      const item = ev.item || {};
      if (item.type === "agent_message" && item.text) texts.push(item.text);
      if (item.type === "command_execution")
        result.tools.push({
          name: "shell",
          status: String(item.status || "completed"),
          summary: String(item.command || "").slice(0, 120),
        });
    }
  }
  result.reply = texts.join("\n\n").trim();
  return result;
}

export function parseAgy(stdout: string): TurnResult {
  try {
    const data = JSON.parse(stdout.slice(stdout.indexOf("{")));
    const reply = String(data.response || "").trim();
    return {
      threadId: data.conversation_id,
      reply,
      tools: [],
      error: data.status === "SUCCESS" && reply ? undefined : String(data.error || data.status),
    };
  } catch {
    return { reply: "", tools: [] };
  }
}

export async function runAccountTurn(
  route: Route,
  sessionId: string,
  cwd: string,
  message: string,
  effort: string | undefined,
  engineHistory: ChatMessage[],
): Promise<{ ok: true; userMessage: ChatMessage; assistantMessage: ChatMessage } | { ok: false; error: string }> {
  const { family, entry } = route;
  const level = effort && entry.efforts?.includes(effort) ? effort : entry.defaultEffort;
  const chat = readState()[sessionId] || { threads: {}, messages: [] };
  const thread = chat.threads[family];
  const history = [...engineHistory, ...chat.messages].sort((a, b) => a.time - b.time);
  const prompt = withContext(
    message,
    history,
    thread?.seen || 0,
    family === "agy" ? AGY_PROMPT_CHARS : 100000,
  );
  const time = Date.now();

  let result: TurnResult;
  let out: Awaited<ReturnType<typeof run>>;
  if (family === "codex") {
    const options = [
      "--json",
      "--skip-git-repo-check",
      "-m",
      entry.id,
      ...(level ? ["-c", `model_reasoning_effort="${level}"`] : []),
    ];
    const args = thread
      ? ["exec", "-s", "read-only", "resume", ...options, thread.id, "-"]
      : ["exec", "-s", "read-only", ...options, "-"];
    out = await run(settings.codex, args, cwd, prompt);
    result = parseCodex(out.stdout);
  } else {
    if (prompt.length > AGY_PROMPT_CHARS)
      return { ok: false, error: "Message too long for this model (30,000 characters max)" };
    const args = [
      `--print=${prompt}`,
      "--model",
      level ? `${entry.id}-${level}` : entry.id,
      "--mode",
      "plan",
      "--output-format",
      "json",
      "--disable-slash-commands",
      ...(path.resolve(cwd) === path.resolve(os.homedir()) ? [] : ["--add-dir", cwd]),
      ...(thread ? ["--conversation", thread.id] : []),
    ];
    out = await run(settings.agy, args, cwd);
    result = parseAgy(out.stdout);
  }

  if (out.timedOut) return { ok: false, error: `${entry.label} took too long to answer` };
  if (result.error || !result.reply) {
    const detail = result.error || out.stderr.trim().split(/\r?\n/).pop() || `exit ${out.code}`;
    return { ok: false, error: `${entry.label}: ${detail}`.slice(0, 240) };
  }

  const userMessage: ChatMessage = {
    id: "ext_u_" + randomUUID(),
    role: "user",
    text: message,
    time,
    tools: [],
  };
  const assistantMessage: ChatMessage = {
    id: "ext_a_" + randomUUID(),
    role: "assistant",
    text: result.reply,
    model: entry.id,
    time: Math.max(Date.now(), time + 1),
    tools: result.tools,
  };
  // Read again: another chat may have saved while this one was running.
  const state = readState();
  const next = state[sessionId] || { threads: {}, messages: [] };
  next.messages = [...next.messages, userMessage, assistantMessage].slice(-200);
  const threadId = result.threadId || thread?.id;
  if (threadId) next.threads[family] = { id: threadId, seen: assistantMessage.time };
  state[sessionId] = next;
  writeState(state);
  return { ok: true, userMessage, assistantMessage };
}
