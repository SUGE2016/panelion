/**
 * 通用元件接入宿主标准事件模型。
 *
 * 规则：元件只 emit event、listen 结果，不碰任何接口。
 * - emitEvent   → window.widgetHost.emit：宿主查页面绑定，有 handler 才代为提交
 * - listenResults → window.widgetHost.listen/on：handler 回调 / SSE 结果按事件名送回 `${id}_${name}`
 */
function host() {
  return (typeof window !== "undefined" && window.widgetHost) || null;
}

function uniq(list) {
  const seen = {};
  return (Array.isArray(list) ? list : [list]).filter((n) => {
    const key = n ? String(n).trim() : "";
    if (!key || seen[key]) return false;
    seen[key] = true;
    return true;
  });
}

/**
 * 读自己保存的属性（Creator 属性面板存的整包，含 config）。受控只读快照，不能翻 store。
 */
export function readProperties(id) {
  const h = host();
  if (!h || !id || typeof h.getProperties !== "function") return null;
  return h.getProperties(id);
}

/**
 * 发一个元件事件。value 不为 undefined 时先登记成元件当前值，供 handler inputs 映射取用。
 * @returns {boolean} 宿主是否就绪
 */
export function emitEvent(id, name, value) {
  const h = host();
  if (!h || !id || !name || typeof h.emit !== "function") return false;
  if (value !== undefined && typeof h.setValue === "function") h.setValue(id, value);
  h.emit({ id, name, payload: value });
  return true;
}

/**
 * 订阅结果事件。names 一般是「元件固定结果名 + 属性面板配的 listen」。
 * @param {Function} onResult (name, payload) => void
 * @returns {Function} 解绑
 */
export function listenResults(id, names, onResult) {
  const h = host();
  const list = uniq(names);
  if (!h || !id || !list.length) return function noop() {};
  if (typeof h.listen === "function") h.listen(id, list);
  const bound = list.map((name) => {
    const fn = (payload) => onResult(name, payload);
    if (typeof h.on === "function") h.on({ id, name }, fn);
    return { name, fn };
  });
  return function unbind() {
    if (typeof h.unlisten === "function") h.unlisten(id);
    bound.forEach(({ name, fn }) => {
      if (typeof h.off === "function") h.off({ id, name }, fn);
    });
  };
}

export function controlSize(size) {
  return size === "mini" ? "small" : size === "medium" || !size ? "default" : size;
}

export function listenRefresh(ids, fn) {
  const h = host();
  const events = uniq(ids).map((id) => ({ id, name: "refresh" }));
  events.forEach((event) => h?.on?.(event, fn));
  return () => events.forEach((event) => h?.off?.(event, fn));
}
