import assert from "node:assert/strict";
import { parseAgyModels, parseCodex, parseAgy, withContext } from "../dist/accounts.js";

const models = parseAgyModels(
  "Fetching available models...\ngemini-4-carbon-high\tGemini Carbon (High)\ngemini-4-carbon-low\tGemini Carbon (Low)\ngemini-pro-orchestrator\tOrchestrator (Carbon)\nclaude-opus-5-5-medium\tClaude Opus 5.5 (Medium)\n",
);
assert.deepEqual(models.map((m) => [m.id, m.label, m.provider, m.efforts, m.defaultEffort]), [
  ["gemini-4-carbon", "Gemini Carbon", "google", ["low", "high"], "low"],
  ["claude-opus-5-5", "Claude Opus 5.5", "anthropic", ["medium"], "medium"],
]);

const codex = parseCodex(
  '{"type":"thread.started","thread_id":"t1"}\n{"type":"item.completed","item":{"type":"error","message":"warning"}}\n{"type":"item.completed","item":{"type":"agent_message","text":"hi"}}\n',
);
assert.equal(codex.threadId, "t1");
assert.equal(codex.reply, "hi");
assert.equal(codex.error, undefined);
assert.equal(parseAgy('{"conversation_id":"c","status":"SUCCESS","response":"ok\\n"}').reply, "ok");
assert.ok(parseAgy('{"status":"ERROR","response":""}').error);

const history = [
  { role: "user", text: "old", time: 1 },
  { role: "assistant", text: "new", time: 5 },
];
assert.equal(withContext("q", history, 9, 1000), "q");
const prompt = withContext("q", history, 2, 1000);
assert.ok(prompt.includes("Assistant: new") && !prompt.includes("User: old") && prompt.endsWith("q"));
console.log("accounts tests passed");
