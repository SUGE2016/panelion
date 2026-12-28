import { isVue2Runtime } from "./widgetLegacyApi";
import { reportWarning } from "@/util/diagnostics";
/**
 * 框架无关宿主。元件只走 window.widgetHost，不碰 Vue.prototype。
 */
import { getPageId } from "./pageSession";
import { resumeScopedWorkflows, runScopedWorkflow } from "./scopedWorkflow";

function busKey(event) {
  if (!event || typeof event !== "object") return "";
  const name = event.name;
  if (!name) return "";
  return event.id ? `${event.id}_${name}` : name;
}

function toast(Vue, text) {
  if (!text) return;
  if (Vue && Vue.prototype && Vue.prototype.$message) {
    Vue.prototype.$message({ message: text, type: "error", duration: 8000 });
  }
}

function isBlank(value) {
  if (value === undefined || value === null || value === "") return true;
  if (typeof value === "number" && !isFinite(value)) return true;
  return false;
}

function isHostEvent(name) {
  if (!name || typeof name !== "string") return false;
  if (name.indexOf("hook:") === 0) return false;
  if (name.indexOf("update:") === 0) return false;
  return true;
}

/**
 * 元件声明表：id → { emits: Set<name>, listens: boolean }，来源是 widget.json（随 Widget 目录下发到 comitem.emits / listens）。
 * 只有宿主（AsyncComponent）能登记；不挂到 window.widgetHost 上，元件自己登记不了。
 * 未登记的 id、未声明的事件名，宿主一律不转。
 */
const declared = {};
const valuesByHost = new WeakMap();

function nameSet(list) {
  const set = Object.create(null);
  (Array.isArray(list) ? list : []).forEach((item) => {
    const n = item && typeof item === "object" ? item.name : item;
    if (n) set[String(n)] = true;
  });
  return set;
}

// Page-local inputs use the widget's existing on/off port handlers. They are
// independent of pageEvent: no handler name is reserved in the workflow catalog.
function localInputs(config, ports, emits) {
  const inputs = new Map();
  for (const item of Array.isArray(config) ? config : []) {
    if (!item || !ports[item.port] || emits[item.port] || !isHostEvent(item.port)) continue;
    if (typeof item.source !== "string" || !item.source || !isHostEvent(item.event)) continue;
    if (item.mode !== "value" && item.mode !== "signal") continue;
    if (item.replay !== undefined && typeof item.replay !== "boolean") continue;
    if (item.mode === "signal" && item.replay) continue;
    // Ambiguous writers on one input must not depend on configuration order.
    inputs.set(item.port, inputs.has(item.port) ? null : { ...item, handlers: new Set() });
  }
  return inputs;
}

function localSource(target, input) {
  if (!Object.prototype.hasOwnProperty.call(declared, input.source)) return null;
  const source = declared[input.source];
  if (!target.pageId || source === target || !source || source.pageId !== target.pageId) return null;
  return source.emits[input.event] ? source : null;
}

function localSnapshot(value) {
  if (value === undefined || typeof value === "function") return undefined;
  try {
    return JSON.stringify({ value });
  } catch (error) {
    return undefined;
  }
}

function localDispatcher() {
  let assigning = false;
  const active = new Set();

  function deliver(fn, snapshot) {
    const previous = assigning;
    assigning = snapshot !== undefined;
    try {
      fn(assigning ? JSON.parse(snapshot) : {});
    } catch (error) {
      reportWarning("input");
    } finally {
      assigning = previous;
    }
  }

  function subscribe(event, fn, remove) {
    if (!event || !event.id) return;
    const target = declared[event.id];
    const input = target && target.inputs.get(event.name);
    if (!input) return;
    if (remove) {
      if (fn) input.handlers.delete(fn);
      else input.handlers.clear();
      return;
    }
    if (typeof fn !== "function" || input.handlers.has(fn)) return;
    input.handlers.add(fn);
    const source = localSource(target, input);
    if (!source || input.mode !== "value" || input.replay !== true) return;
    const snapshot = source.committed.get(input.event);
    if (snapshot !== undefined) deliver(fn, snapshot);
  }

  function dispatch(event, source, payload) {
    if (!source.pageId) return;
    const snapshot = localSnapshot(payload === undefined ? source.value : payload);
    source.committed.set(event.name, snapshot);
    active.add(source);
    try {
      for (const target of Object.values(declared)) {
        for (const input of target.inputs.values()) {
          if (!input || input.event !== event.name || localSource(target, input) !== source) continue;
          if (input.mode === "value" && snapshot === undefined) continue;
          for (const fn of Array.from(input.handlers)) {
            if (input.handlers.has(fn)) deliver(fn, input.mode === "value" ? snapshot : undefined);
          }
        }
      }
    } finally {
      active.delete(source);
    }
  }

  return { subscribe, dispatch, blocked: (source) => assigning || active.has(source) };
}

export function registerWidget(id, decl) {
  if (!id) return;
  const d = decl || {};
  const emits = nameSet(d.emits);
  const registration = {
    emits,
    pageId: d.pageId,
    committed: new Map(),
    inputs: localInputs(d.localInputs, nameSet(d.listens), emits),
    listens: Array.isArray(d.listens) && d.listens.length > 0,
  };
  declared[id] = registration;
  return () => {
    if (declared[id] === registration) unregisterWidget(id);
  };
}

export function unregisterWidget(id) {
  if (!id) return;
  delete declared[id];
  const host = window.widgetHost;
  const values = valuesByHost.get(host);
  if (values) delete values[id];
  if (host && host.unlisten) host.unlisten(id);
}

export function installHost({ Vue, store, widget, bus, runtimeBase }) {
  const values = {};
  const local = localDispatcher();
  const listenByName = {};
  const listenByWidget = {};
  const listenPortByWidget = {};

  function pageBinding(widgetId, eventName) {
    const all = store && store.state && store.state.widgets && store.state.widgets.pageEvent;
    if (!all) return null;
    return all[widgetId + "_" + eventName] || null;
  }

  function collectInputs(binding) {
    const spec = (binding.data && binding.data.inputs) || {};
    const keys = Object.keys(spec);
    // handler 没声明 inputs（如 Node-RED 流程）：纯触发，data 为空对象
    if (!keys.length) {
      return { data: {} };
    }
    const data = {};
    for (let i = 0; i < keys.length; i++) {
      const field = keys[i];
      const src = spec[field];
      if (!src) {
        return { error: "未映射输入 " + field };
      }
      const val = values[src];
      if (isBlank(val)) {
        return { error: "输入为空：" + field };
      }
      data[field] = val;
    }
    return { data };
  }

  function activePage() {
    // Another tab may change the last selected page in localStorage.
    const route = window.location.hash.match(/^#\/app\/([^/?]+)/);
    return route ? route[1] : getPageId();
  }

  function deliverReply(frame) {
    const recipient = frame.target.widgetId;
    const output = frame.result.output;
    if (activePage() !== frame.target.pageId || !host.listeners(output).includes(recipient)) return false;
    const data = JSON.parse(frame.result.json);
    const port = host.listenPort(recipient);
    bus.$emit(recipient + "_" + port, data);
    if (port !== output) bus.$emit(recipient + "_" + output, data);
    return true;
  }

  function workflowError(error) {
    if (error.name !== "AbortError") toast(Vue, error.message);
  }

  function commitWorkflow(event, binding) {
    const collected = collectInputs(binding);
    if (collected.error) {
      toast(Vue, collected.error);
      return;
    }
    const appInfo = JSON.parse(localStorage.getItem("selectAppInfo") || "{}");
    const target = binding.target || {};
    const pageId = target.pageId || getPageId() || "";
    const baseUrl = (window._config && (window._config.baseUrl || window._config.baseUrlMaps)) || "";
    const ax = widget && widget.service;
    if (!ax || !pageId) {
      toast(Vue, !ax ? "宿主 service 未就绪" : "未绑定页面，无法提交");
      return;
    }
    if (binding.scoped) {
      const appId = target.appId || appInfo.id || "";
      runScopedWorkflow({
        appId, pageId, bindingId: binding.id, data: collected.data,
        onResult: deliverReply,
      }).catch(workflowError);
      return;
    }
    // 元件不能直接打接口；宿主内部代提交 event，这是唯一的 HTTP 出口
    (typeof ax.request === "function" ? ax.request.bind(ax) : ax)({
      url: baseUrl + "/widgets/event",
      method: "post",
      data: {
        timestamp: Math.floor(Date.now() / 1000),
        eventName: event.name,
        eventId: widget && widget.uuid ? widget.uuid() : String(Date.now()),
        instanceId: sessionStorage.getItem("instanceId"),
        target: {
          appId: target.appId || appInfo.id || "",
          pageId: pageId,
          widgetId: event.id,
        },
        data: collected.data,
      },
    }).catch(function () {});
  }

  const host = {
    version: 1,
    runtimeBase: runtimeBase || "/widget-runtime/",
    runtimeLoad: {},
    get Vue() { return isVue2Runtime(Vue) ? Vue : window.vue; },
    // 不暴露 api / widget / service / store：元件只能 emit event / listen 结果，接口访问全部在 handler 侧；
    // 状态只能通过下面注册过的受控口子拿（自己的属性、登记过的值），不能自行翻 store
    getProperties(id) {
      const all = store && store.state && store.state.widgets && store.state.widgets.pageDataProperties;
      const own = all && id ? all[id] : null;
      return own ? JSON.parse(JSON.stringify(own)) : null;
    },
    refreshPage(id, value) {
      const source = declared[id];
      if (source?.emits?.change && source.pageId && !local.blocked(source)) {
        bus.$emit(source.pageId + "_refresh", value);
      }
    },
    setFullscreen(id, enabled) {
      const source = declared[id];
      if (source?.emits?.change && typeof enabled === "boolean" && !local.blocked(source)) {
        bus.$emit(enabled ? "fullScreen" : "exitScreen");
      }
    },
    setValue(id, value) {
      if (id) values[id] = value;
      if (declared[id]) declared[id].value = value;
    },
    getValue(id) {
      return id ? values[id] : undefined;
    },
    getValues() {
      return Object.assign({}, values);
    },
    listen(id, names, port) {
      host.unlisten(id);
      const d = declared[id];
      if (!d || !d.listens) {
        reportWarning("undeclared");
        return;
      }
      const list = Array.isArray(names) ? names.filter(Boolean) : names ? [names] : [];
      listenByWidget[id] = list;
      listenPortByWidget[id] = port || "in";
      list.forEach((name) => {
        if (!listenByName[name]) listenByName[name] = {};
        listenByName[name][id] = true;
      });
      if (list.length && window.__kanbanAppId) {
        resumeScopedWorkflows(window.__kanbanAppId, activePage(), deliverReply, workflowError);
      }
    },
    unlisten(id) {
      const prev = listenByWidget[id] || [];
      prev.forEach((name) => {
        if (listenByName[name]) delete listenByName[name][id];
      });
      delete listenByWidget[id];
      delete listenPortByWidget[id];
    },
    listenPort(id) {
      return listenPortByWidget[id] || "in";
    },
    listeners(name) {
      return Object.keys(listenByName[name] || {});
    },
    emit(event, payload) {
      if (!event || !event.id || !isHostEvent(event.name)) return;
      const d = declared[event.id];
      if (!d || !d.emits[event.name]) {
        reportWarning("undeclared");
        return;
      }
      if (local.blocked(d)) return;
      local.dispatch(event, d, event.payload !== undefined ? event.payload : payload);
      const key = busKey(event);
      if (key && bus && bus.$emit) bus.$emit(key, event.payload !== undefined ? event.payload : payload);
      const binding = pageBinding(event.id, event.name);
      if (!binding) return;
      if (binding.enabled === false) return;
      if (binding.handler === "refresh" || binding.handler === "navigate") {
        if (widget && widget.handlerBus) widget.handlerBus(event.id, event.name);
        return;
      }
      if (binding.handler) commitWorkflow(event, binding);
    },
    on(event, fn) {
      const key = typeof event === "string" ? event : busKey(event);
      if (key && bus && bus.$on) bus.$on(key, fn);
      local.subscribe(event, fn, false);
    },
    off(event, fn) {
      const key = typeof event === "string" ? event : busKey(event);
      if (key && bus && bus.$off) bus.$off(key, fn);
      local.subscribe(event, fn, true);
    },
  };
  // 冻结：元件不能往 host 上挂东西、也不能改写口子；能用的就是上面这几个
  valuesByHost.set(host, values);
  Object.freeze(host);
  window.widgetHost = host;
  return host;
}
