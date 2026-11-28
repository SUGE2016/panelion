function host() {
  return window.widgetHost || {};
}

// 只走宿主注册的受控口子 getProperties(id) 拿自己的属性；不翻 store
function readConfig(id) {
  const api = host();
  const saved = id && typeof api.getProperties === "function" ? api.getProperties(id) : null;
  if (!saved || typeof saved !== "object") return {};
  if (saved.config && typeof saved.config === "object") {
    return Object.assign({}, saved, saved.config);
  }
  return saved;
}

function watchConfig(id, fn) {
  const api = host();
  if (!id || !api.on) return function noop() {};
  const name = id + "_configUpdate";
  api.on(name, fn);
  return function off() {
    if (api.off) api.off(name, fn);
  };
}

function isTrue(value) {
  return value === true || value === "true" || value === 1 || value === "1";
}

const IN_PORT = "in";

function listenChannel(props) {
  if (!props) return "";
  const ev = props.listenEvent != null ? String(props.listenEvent).trim() : "";
  if (ev) return ev;
  return props.listen != null ? String(props.listen).trim() : "";
}

function bindInbound(id, channel, onData, port) {
  const api = host();
  const p = port || IN_PORT;
  const ch = channel ? String(channel).trim() : "";
  if (!id) return function noop() {};
  if (ch && api.listen) api.listen(id, [ch], p);
  if (onData && api.on) api.on({ id: id, name: p }, onData);
  return function unbind() {
    if (api.unlisten) api.unlisten(id);
    if (onData && api.off) api.off({ id: id, name: p }, onData);
  };
}

function payloadText(payload) {
  if (payload == null) return "";
  if (typeof payload !== "object") return String(payload);
  const data = payload.data && typeof payload.data === "object" ? payload.data : payload;
  if (data.value != null) return String(data.value);
  if (data.text != null) return String(data.text);
  if (data.url != null) return String(data.url);
  if (data.src != null) return String(data.src);
  return "";
}

module.exports = { isTrue, host, readConfig, watchConfig, payloadText, listenChannel, bindInbound, IN_PORT };
