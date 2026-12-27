// Keep request URLs, raw errors, event names and widget payloads out of browser logs.
const messages = Object.freeze({
  request: "接口请求失败",
  state: "无法恢复会话状态",
  realtime: "实时消息处理失败",
  bindings: "事件绑定加载失败",
  invalidEvent: "事件名称无效",
  invalidHandler: "事件处理器无效",
  handler: "事件处理器执行失败",
  unsubscribe: "取消事件订阅失败",
  intercept: "客户端事件拦截器安装失败",
  callback: "客户端回调执行失败",
  ready: "客户端就绪回调失败",
  input: "元件输入处理失败",
  undeclared: "元件使用了未声明的事件",
});

export function reportWarning(code, status) {
  if (typeof code !== "string" || !Object.prototype.hasOwnProperty.call(messages, code)) return;
  const http = code === "request" && Number.isInteger(status) && status >= 400 && status <= 599;
  const message = messages[code] + (http ? " HTTP " + status : "");
  if (typeof console !== "undefined" && console.warn) console.warn("[Panelion] " + message);
  return message;
}
