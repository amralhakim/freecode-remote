import { spawn } from "node:child_process";
import { mkdtempSync, mkdirSync, writeFileSync, readFileSync, rmSync } from "node:fs";
import { resolve } from "node:path";
import { once } from "node:events";
import assert from "node:assert/strict";
import WebSocket from "ws";
import net from "node:net";
import { setTimeout as sleep } from "node:timers/promises";
const probe = net.createServer().listen(0, "127.0.0.1");
await once(probe, "listening");
const port = probe.address().port;
probe.close();
const cwd = mkdtempSync(resolve("smoke-"));
const fcDir = cwd + "/fc-recent";
mkdirSync(fcDir + "/chats", { recursive: true });
writeFileSync(
  fcDir + "/desktop.json",
  JSON.stringify([
    {
      id: "local_sync_test",
      title: "Synced Demo",
      location: { directory: cwd },
      archived: false,
      openedAt: Date.now(),
    },
  ]),
);
writeFileSync(
  fcDir + "/chats/desktop.json",
  JSON.stringify([
    {
      project: {
        id: "local_sync_test",
        title: "Synced Demo",
        location: { directory: cwd },
        archived: false,
      },
      rootArchived: false,
      chats: [
        {
          id: "ses_freecode_chat_test1234",
          title: "Fix sync bug",
          archived: false,
          lastActivityAt: Date.now(),
        },
      ],
    },
  ]),
);
writeFileSync(
  cwd + "/.env",
  "PORT=" + port + "\r\nFREECODE_RECENT_DIR=" + fcDir + "\r\n",
);
writeFileSync(cwd + "/projects.json", "[]");
// Isolate the launch test from real credentials and API calls.
writeFileSync(cwd + "/freecode.cmd", "@echo off\r\necho CLI_SHIM_READY %*\r\n");
process.env.PATH = cwd + ";" + process.env.PATH;
const child = spawn(process.execPath, [resolve("dist/server.js")], {
  cwd,
  stdio: ["ignore", "pipe", "inherit"],
});
const base = "http://127.0.0.1:" + port;
let socket;
try {
  await once(child.stdout, "data");
  const token = readFileSync(cwd + "/.env", "utf8")
    .split("BRIDGE_TOKEN=")[1]
    .trim();
  const headers = {
    Authorization: "Bearer " + token,
    "Content-Type": "application/json",
  };
  const api = async (url, method = "GET", body) => {
    const r = await fetch(base + "/api/" + url, {
      headers,
      method,
      body: JSON.stringify(body),
    });
    assert.ok(r.ok, url + " " + r.status);
    return r.headers.get("content-type")?.includes("json") ? r.json() : null;
  };
  assert.equal((await fetch(base + "/api/health")).status, 401);
  assert.equal((await api("health")).activeSessions, 0);
  const syncedProjects = await api("projects");
  assert.equal(syncedProjects.length, 1);
  assert.equal(syncedProjects[0].name, "Synced Demo");
  assert.equal(syncedProjects[0].sessionId, "ses_freecode_chat_test1234");
  const syncedChats = await api("conversations");
  assert.equal(syncedChats.length, 1);
  assert.equal(syncedChats[0].title, "Fix sync bug");
  assert.equal(
    (await fetch(base + "/api/projects/local_sync_test", { headers, method: "DELETE" })).status,
    409,
  );
  const p = await api("projects", "POST", { name: "sandbox", path: cwd });
  const s = await api("sessions", "POST", {
    projectId: p.id,
    autoStartFreecode: false,
  });
  const url = base.replace("http", "ws") + "/ws/sessions/" + s.id;
  const denied = new WebSocket(url);
  assert.match((await once(denied, "error"))[0].message, /401/);
  const frames = [];
  function connect(query = false) {
    socket = new WebSocket(url + (query ? "?token=" + token : ""), {
      headers: query ? {} : headers,
    });
    socket.on("message", (raw) => frames.push(JSON.parse(raw)));
  }
  async function wait(ok) {
    for (let i = 0; i < 400; i++) {
      if (ok()) return;
      await sleep(50);
    }
    throw Error("Timeout " + JSON.stringify(frames).slice(-400));
  }
  connect();
  await wait(() => frames.map(f=>f.data).join("").includes("PS "));
  socket.send(JSON.stringify({ type: "resize", cols: 82, rows: 30 }));
  await wait(() => frames.some((f) => f.cols === 82));
  socket.send(
    JSON.stringify({ type: "input", data: "Write-Output (1234*5678)\r\n" }),
  );
  await wait(() =>
    frames
      .map((f) => f.data)
      .join("")
      .includes("7006652"),
  );
  socket.close();
  await once(socket, "close");
  frames.length = 0;
  connect(true);
  await wait(
    () => frames[0]?.type === "history" && frames[0].data.includes("7006652"),
  );
  await api("sessions/" + s.id + "/resize", "POST", { cols: 90, rows: 24 });
  await api("sessions/" + s.id, "DELETE");
  await wait(() => frames.some((f) => f.status === "exited"));
  const auto = await api("sessions", "POST", { cwd, autoStartFreecode: true });
  for (let n = 0; n < 100; n++) {
    await sleep(80);
    if (
      (await api("sessions")).find((item) => item.id === auto.id)
        ?.lastOutputPreview
    )
      break;
  }
  const stream = new WebSocket(
    base.replace("http", "ws") + "/ws/sessions/" + auto.id,
    { headers },
  );
  let log = "";
  stream.on("message", (raw) => {
    log += JSON.parse(raw).data || "";
  });
  await wait(() => log.includes("CLI_SHIM_READY"));
  stream.close();
  await api("sessions/" + auto.id, "DELETE");
  for(let i=0;i<100;i++){
    if(!(await api("sessions")).length)break;
    await sleep(100);
  }
  assert.equal((await api("sessions")).length,0);
  await api("projects/" + p.id, "DELETE");
  console.log(
    "PASS authentication, projects, PTY, input, resize, reconnection, termination",
  );
} catch(err) {
  console.error(err);
  process.exitCode=1;
} finally {
  socket?.terminate();
  child.kill();
  if (child.exitCode === null)
    await Promise.race([once(child, "exit"), sleep(1000)]);
  rmSync(cwd, { recursive: true, force: true, maxRetries: 8, retryDelay: 150 });
}
