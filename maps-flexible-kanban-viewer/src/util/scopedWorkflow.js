/** Per-page subscriptions and per-execution result streams. No global result broadcast. */
const subscriptions = new Map();
const jobs = new Set();
const storageKey = "panelion.workflow.pending";
const requests = "/api/v2/workflow/requests";
const pending = new Map();
const resumable = new Set();

// A new tab may inherit a copy of its opener's sessionStorage. Only reload can resume it.
function remember() {
  try {
    if (pending.size) sessionStorage.setItem(storageKey, JSON.stringify([...pending.values()]));
    else sessionStorage.removeItem(storageKey);
  } catch (_) { /* Storage may be unavailable. The live stream still works. */ }
}
if (typeof window !== "undefined") {
  try {
    const nav = window.performance.getEntriesByType("navigation")[0];
    if (nav && nav.type === "reload") {
      for (const item of JSON.parse(sessionStorage.getItem(storageKey) || "[]")) {
        if (item && item.deadline > Date.now() && item.deadline <= Date.now() + 300000 &&
            [item.appId, item.pageId, item.subscriptionId, item.clientRequestId].every(id => typeof id === "string" && id) &&
            Number.isSafeInteger(item.after) && item.after >= 0) {
          pending.set(item.clientRequestId, item);
          resumable.add(item.clientRequestId);
        }
      }
    }
  } catch (_) { /* Ignore a damaged or unsupported session. */ }
  remember();
}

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
const opening = new Map();
const receivers = new Map();
const subscriptionPath = "/api/v2/workflow/subscriptions";

async function subscription(appId, pageId) {
  const key = JSON.stringify([authorization(), appId, pageId]);
  const old = subscriptions.get(key);
  if (old && new Date(old.expiresAt).getTime() > Date.now() + 5000) return old;
  if (!opening.has(key)) {
    const request = api(subscriptionPath, "POST", { appId, pageId, receiveShared: true })
      .then(created => {
        if (opening.get(key) === request && key === JSON.stringify([authorization(), appId, pageId])) {
          subscriptions.set(key, created);
        }
        return created;
      }).finally(() => {
        if (opening.get(key) === request) opening.delete(key);
      });
    opening.set(key, request);
  }
  return opening.get(key);
}

export function matchesDelivery(frame, sub, after) {
  return !!(frame && frame.target && frame.result && Number.isSafeInteger(frame.offset) &&
    frame.offset > after && frame.target.appId === sub.appId && frame.target.pageId === sub.pageId &&
    frame.target.revision === sub.revision);
}

// One passive reader per mounted page. A retry reads the same cursor, never starts work.
function receiveShared(appId, pageId, onResult, onError) {
  const owner = authorization();
  const key = JSON.stringify([owner, appId, pageId]);
  if (receivers.has(key)) return;
  const reader = new AbortController();
  receivers.set(key, reader);
  let after = 0;
  let previous;
  let timer;
  let enabled;
  const active = () => !reader.signal.aborted && authorization() === owner;
  reader.signal.addEventListener("abort", () => clearTimeout(timer));
  async function poll() {
    if (!active()) return;
    try {
      if (enabled === undefined) enabled = (await accessMode()).mode === "controlled";
      if (!active() || !enabled) return;
      const sub = await subscription(appId, pageId);
      if (!active() || !sub.receiveShared) return;
      if (previous !== sub.id) after = 0;
      previous = sub.id;
      const path = subscriptionPath + "/" + encodeURIComponent(sub.id) + "/deliveries?after=" + after;
      const batch = await api(path, "GET", undefined, reader.signal);
      for (const frame of batch.items) {
        if (!active()) return;
        if (matchesDelivery(frame, sub, after)) {
          onResult(frame);
          after = frame.offset;
        }
      }
      after = Math.max(after, batch.after);
    } catch (error) {
      if (!active()) return;
      if (error.status >= 400 && error.status < 500 && error.status !== 429) {
        onError(error);
        return;
      }
    }
    if (active()) timer = setTimeout(poll, 1500);
  }
  poll();
}
export function resetScopedWorkflows() {
  for (const reader of receivers.values()) reader.abort();
  receivers.clear();
  opening.clear();
  for (const job of jobs) job.abort();
  jobs.clear();
  resumable.clear();
  pending.clear();
  remember();
  for (const sub of subscriptions.values()) {
    api("/api/v2/workflow/subscriptions/" + encodeURIComponent(sub.id), "DELETE").catch(() => {});
  }
  subscriptions.clear();
}
if (typeof window !== "undefined") window.addEventListener("hashchange", resetScopedWorkflows);

async function readStream(item, executionId, owner, controller, onResult, minimum) {
  const response = await fetch(baseUrl() + "/api/v2/workflow/executions/" +
    encodeURIComponent(executionId) + "/stream?subscriptionId=" + encodeURIComponent(item.subscriptionId) + "&after=" + item.after, {
    headers: { Authorization: authorization(), Accept: "text/event-stream" }, signal: controller.signal,
  });
  if (!response.ok || !response.body) {
    const error = new Error("结果订阅失败：" + response.status);
    error.status = response.status;
    if (response.status === 409) {
      const reason = await response.json().catch(() => null);
      error.resync = reason && reason.errorCode === "RESYNC_REQUIRED";
    }
    throw error;
  }
  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  try {
    while (!controller.signal.aborted) {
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
        if (!matchesReply(frame, { ...item, executionId }, item.after)) continue;
        if (controller.signal.aborted || owner !== authorization()) return true;
        if (frame.result.sequence < minimum) continue;
        if (onResult(frame) === false) return false;
        item.after = frame.result.sequence;
        if (frame.result.kind === "COMPLETED" || frame.result.kind === "FAILED") return true;
        remember();
      }
    }
  } finally { await reader.cancel().catch(() => {}); }
  return false;
}

function transient(error) {
  return error instanceof TypeError || error.status === 429 || error.status >= 500;
}

async function follow(item, onResult, start) {
  const controller = new AbortController();
  jobs.add(controller);
  const owner = authorization();
  let timer;
  function expire() {
    clearTimeout(timer);
    timer = setTimeout(() => controller.abort(), Math.max(0, item.deadline - Date.now()));
  }
  expire();
  pending.set(item.clientRequestId, item);
  remember();
  try {
    let executionId;
    let delay = 500;
    let misses = 0;
    let resync = false;
    let minimum = 0;
    while (!controller.signal.aborted && authorization() === owner) {
      try {
        if (!executionId) {
          // A lost response may follow a committed request. Never repeat the POST.
          const submit = start;
          start = null;
          const receipt = submit
            ? await api(requests, "POST", submit, controller.signal)
            : await api(requests + "?subscription-id=" + encodeURIComponent(item.subscriptionId) +
                "&client-request-id=" + encodeURIComponent(item.clientRequestId), "GET", undefined, controller.signal);
          if (controller.signal.aborted || owner !== authorization()) return;
          if (["CANCELLED", "DELIVERY_STOPPED"].includes(receipt.cancellation)) return;
          if (["rejected", "not_sent"].includes(receipt.dispatch) || !receipt.executionId) {
            throw new Error("流程未启动，请查看执行记录");
          }
          if (resync) {
            // A restored log may have gaps. Apply only its latest known state and later events.
            if (!Number.isSafeInteger(receipt.sequence) || receipt.sequence < 0) {
              throw new Error("无法确认流程回执序号");
            }
            minimum = receipt.sequence;
            item.after = 0;
          }
          executionId = receipt.executionId;
          item.deadline = Date.parse(receipt.deadline);
          if (!Number.isFinite(item.deadline) || item.deadline <= Date.now()) throw new Error("流程执行超时");
          expire();
          remember();
        }
        const before = item.after;
        if (await readStream(item, executionId, owner, controller, onResult, minimum)) return;
        if (item.after !== before) delay = 500;
      } catch (error) {
        if (controller.signal.aborted) break;
        if (error.resync && !resync) {
          resync = true;
          executionId = null;
          continue;
        }
        // The first write may still be committing after its HTTP connection broke.
        const committing = !executionId && error.status === 404 && misses++ < 2;
        if (!committing && !transient(error)) throw error;
      }
      await new Promise(resolve => setTimeout(resolve, delay));
      delay = Math.min(delay * 2, 5000);
    }
    if (Date.now() >= item.deadline) throw new Error("流程执行超时");
  } finally {
    clearTimeout(timer);
    jobs.delete(controller);
    pending.delete(item.clientRequestId);
    remember();
  }
}

export function resumeScopedWorkflows(appId, pageId, onResult, onError) {
  receiveShared(appId, pageId, onResult, onError);
  for (const key of resumable) {
    const item = pending.get(key);
    if (item.appId !== appId || item.pageId !== pageId) continue;
    resumable.delete(key);
    subscriptions.set("restore:" + item.subscriptionId, { id: item.subscriptionId });
    follow(item, onResult).catch(onError);
  }
}

export async function runScopedWorkflow({ appId, pageId, bindingId, data, onResult }) {
  const owner = authorization();
  const hash = window.location.hash;
  const sub = await subscription(appId, pageId);
  if (authorization() !== owner || hash !== window.location.hash) return;
  const bytes = new Uint8Array(16);
  window.crypto.getRandomValues(bytes);
  const clientRequestId = Array.from(bytes, n => n.toString(16).padStart(2, "0")).join("");
  const item = { appId, pageId, subscriptionId: sub.id, clientRequestId, after: 0, deadline: Date.now() + 300000 };
  return follow(item, onResult, { subscriptionId: sub.id, bindingId, clientRequestId, data });
}
