/** Per-page subscriptions and per-execution result streams. No global result broadcast. */
const subscriptions = new Map();
const jobs = new Set();

function baseUrl() {
  const prefix = (window._config && window._config.baseUrl) || "flexible-kanban";
  return "/" + String(prefix).replace(/^\/+|\/+$/g, "");
}
function authorization() {
  const token = sessionStorage.getItem("token") || "";
  return /^Bearer /i.test(token) ? token : "Bearer " + token;
}
async function api(path, method, body, signal) {
  const response = await fetch(baseUrl() + path, {
    method,
    headers: { Authorization: authorization(), "Content-Type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal,
  });
  if (!response.ok) {
    const error = new Error("HTTP " + response.status);
    error.status = response.status;
    throw error;
  }
  return response.json();
}
export function matchesReply(frame, expected, after) {
  return !!(frame && frame.target && frame.result &&
    frame.executionId === expected.executionId && frame.subscriptionId === expected.subscriptionId &&
    frame.target.appId === expected.appId && frame.target.pageId === expected.pageId &&
    Number.isSafeInteger(frame.result.sequence) && frame.result.sequence > after);
}
export async function accessMode() {
  return api("/api/access/mode", "GET");
}
async function subscription(appId, pageId) {
  const key = authorization() + ":" + appId + ":" + pageId;
  const old = subscriptions.get(key);
  if (old && new Date(old.expiresAt).getTime() > Date.now() + 5000) return old;
  const created = await api("/api/v2/workflow/subscriptions", "POST", { appId, pageId });
  subscriptions.set(key, created);
  return created;
}
export function resetScopedWorkflows() {
  for (const job of jobs) job.abort();
  jobs.clear();
  for (const sub of subscriptions.values()) {
    api("/api/v2/workflow/subscriptions/" + encodeURIComponent(sub.id), "DELETE").catch(() => {});
  }
  subscriptions.clear();
}
if (typeof window !== "undefined") window.addEventListener("hashchange", resetScopedWorkflows);

export async function runScopedWorkflow({ appId, pageId, bindingId, data, onResult }) {
  const controller = new AbortController();
  jobs.add(controller);
  let done = false;
  let after = 0;
  let receipt;
  try {
    const sub = await subscription(appId, pageId);
    if (controller.signal.aborted) return;
    const bytes = new Uint8Array(16);
    window.crypto.getRandomValues(bytes);
    const clientRequestId = Array.from(bytes, n => n.toString(16).padStart(2, "0")).join("");
    receipt = await api("/api/v2/workflow/requests", "POST", {
      subscriptionId: sub.id, bindingId, clientRequestId, data,
    }, controller.signal);
    if (receipt.state !== "accepted") throw new Error("流程启动状态待确认，请查看执行记录");
    const expected = { ...receipt, appId, pageId };
    while (!done && !controller.signal.aborted) {
      if (Date.now() >= new Date(receipt.deadline).getTime()) throw new Error("流程执行超时");
      const response = await fetch(baseUrl() + "/api/v2/workflow/executions/" +
        encodeURIComponent(receipt.executionId) + "/stream?subscriptionId=" + encodeURIComponent(sub.id) + "&after=" + after, {
        headers: { Authorization: authorization(), Accept: "text/event-stream" }, signal: controller.signal,
      });
      if (!response.ok || !response.body) throw new Error("结果订阅失败：" + response.status);
      const reader = response.body.getReader();
      const decoder = new TextDecoder();
      let buffer = "";
      try {
        while (!done) {
          if (Date.now() >= new Date(receipt.deadline).getTime()) throw new Error("流程执行超时");
          const chunk = await reader.read();
          if (chunk.done) break;
          buffer += decoder.decode(chunk.value, { stream: true });
          buffer = buffer.replace(/\r\n/g, "\n");
          if (buffer.length > 262144) throw new Error("结果消息过大");
          let split;
          while ((split = buffer.indexOf("\n\n")) >= 0) {
            const block = buffer.slice(0, split);
            buffer = buffer.slice(split + 2);
            const json = block.split("\n").filter(line => line.startsWith("data:")).map(line => line.slice(5).trim()).join("\n");
            if (!json) continue;
            const frame = JSON.parse(json);
            if (!matchesReply(frame, expected, after)) continue;
            after = frame.result.sequence;
            if (!controller.signal.aborted) onResult(frame);
            done = frame.result.kind === "COMPLETED" || frame.result.kind === "FAILED";
          }
        }
      } finally { await reader.cancel().catch(() => {}); }
      if (!done && !controller.signal.aborted) await new Promise(resolve => setTimeout(resolve, 1000));
    }
  } finally { jobs.delete(controller); }
}
