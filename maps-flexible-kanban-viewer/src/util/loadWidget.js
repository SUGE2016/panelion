import { isVue2Runtime } from "./widgetLegacyApi.js";
import { ensureWidgetLibraries } from "./widgetLibraries.js";

const RUNTIMES = { vue2: true, vue3: true, react: true };

function host() {
  return window.widgetHost || {};
}

function runtimeUrl(runtime) {
  const base = host().runtimeBase || "/widget-runtime/";
  const files = { vue2: "vue2.js", vue3: "vue3.js", react: "react.js" };
  const file = files[runtime];
  if (!file) return "";
  return base.endsWith("/") ? base + file : `${base}/${file}`;
}

function runtimeReady(runtime) {
  if (runtime === "vue2") {
    return isVue2Runtime(host().Vue || window.vue);
  }
  if (runtime === "vue3") return !!window.Vue3;
  if (runtime === "react") return !!(window.React && window.ReactDOM);
  return false;
}

function loadCache() {
  if (!window.widgetHost) window.widgetHost = {};
  if (!window.widgetHost.runtimeLoad) window.widgetHost.runtimeLoad = {};
  return window.widgetHost.runtimeLoad;
}

function loadScript(src, runtime) {
  return new Promise((resolve, reject) => {
    const marked = document.querySelector(`script[data-runtime="${runtime}"]`);
    if (marked) {
      if (runtimeReady(runtime)) {
        resolve();
        return;
      }
      marked.addEventListener("load", () => resolve());
      marked.addEventListener("error", () => reject(new Error("runtime 加载失败：" + runtime)));
      return;
    }
    const script = document.createElement("script");
    script.src = src;
    script.async = true;
    script.setAttribute("data-runtime", runtime);
    script.onload = () => resolve();
    script.onerror = () => reject(new Error("runtime 加载失败：" + runtime));
    document.head.appendChild(script);
  });
}

export function ensureRuntime(runtime) {
  if (!RUNTIMES[runtime]) {
    return Promise.reject(new Error("元件未声明 runtime（vue2 / vue3 / react）"));
  }
  const cache = loadCache();
  if (cache[runtime]) return cache[runtime];
  if (runtimeReady(runtime)) {
    cache[runtime] = Promise.resolve();
    return cache[runtime];
  }
  const src = runtimeUrl(runtime);
  if (!src) {
    return Promise.reject(new Error("未知 runtime：" + runtime));
  }
  cache[runtime] = loadScript(src, runtime).then(() => {
    if (!runtimeReady(runtime)) {
      throw new Error("runtime 未就绪：" + runtime);
    }
  }).catch((error) => {
    const script = document.querySelector(`script[data-runtime="${runtime}"]`);
    if (script) script.remove();
    delete cache[runtime];
    throw error;
  });
  return cache[runtime];
}

export function evalWidgetPack(source) {
  if (!source || typeof source !== "string") {
    throw new Error("元件脚本为空");
  }
  const attempts = [source, source.trim() + "}"];
  let last;
  for (let i = 0; i < attempts.length; i++) {
    try {
      return new Function(`return ${attempts[i]}`)();
    } catch (e) {
      last = e;
    }
  }
  throw last;
}

function defineStubElement(exported) {
  if (typeof customElements === "undefined" || customElements.get(exported.tag)) {
    return;
  }
  const name = exported.name || exported.tag;
  customElements.define(
    exported.tag,
    class extends HTMLElement {
      connectedCallback() {
        this.style.cssText =
          "display:block;width:100%;height:100%;box-sizing:border-box;padding:8px;";
        this.textContent = name;
      }
    }
  );
}

export async function resolveWidgetExport(exported) {
  return createCeHost(await resolveWidgetTag(exported), exported);
}

export async function resolveWidgetTag(exported) {
  if (!exported || exported.format !== "custom-element" || !exported.tag) {
    throw new Error("元件只认 Custom Element（format=custom-element + tag）");
  }
  if (!RUNTIMES[exported.runtime]) {
    throw new Error("元件未声明 runtime（vue2 / vue3 / react）");
  }
  await ensureRuntime(exported.runtime);
  await ensureWidgetLibraries(exported);
  if (typeof exported.install === "function") {
    if (exported.revisionTag) exported.install(exported.revisionTag);
    else exported.install();
  }
  const tag = exported.revisionTag || exported.tag;
  if (exported.revisionTag && !customElements.get(tag)) {
    throw new Error("元件版本未注册");
  }
  if (!exported.revisionTag) defineStubElement(exported);
  return tag;
}

export function createCeHost(tag, widgetExport) {
  return {
    name: "WidgetCeHost",
    inheritAttrs: false,
    render(h) {
      return h("div", {
        class: "widget-ce-slot",
        style: { width: "100%", height: "100%" },
      });
    },
    mounted() {
      this._ce = document.createElement(tag);
      this._ce.style.width = "100%";
      this._ce.style.height = "100%";
      this._ce.style.display = "block";
      this.pushProps();
      this.$el.appendChild(this._ce);
    },
    // The Vue 3 compatibility layer exposes $listeners as a non-reactive snapshot.
    updated() {
      this.pushProps();
    },
    watch: {
      $attrs: {
        deep: true,
        handler() {
          this.pushProps();
        },
      },
    },
    beforeDestroy() {
      if (this._ce && this._ce.parentNode) {
        this._ce.parentNode.removeChild(this._ce);
      }
      this._ce = null;
    },
    methods: {
      getEditComponents() {
        const exported = this.$options.widgetExport || {};
        const properties = Array.isArray(exported.properties) ? exported.properties : [];
        return JSON.parse(JSON.stringify(properties));
      },
      pushProps() {
        if (!this._ce) return;
        this._ce.widgetProps = Object.assign({}, this.$attrs);
        this._ce.widgetListeners = Object.assign({}, this.$listeners);
        if (typeof this._ce.refreshWidget === "function") this._ce.refreshWidget();
        else if (this._ce._vm) this._ce._vm.$forceUpdate(); // Published Vue 2 packs.
      },
    },
    widgetExport: widgetExport || {},
  };
}

const resolved = new Map();

export function loadWidget(url, request) {
  if (resolved.has(url)) return resolved.get(url);
  const pending = Promise.resolve().then(() => request(url)).then((res) => {
    if (!res || res.code !== 0 || !res.result) {
      throw new Error((res && res.message) || "元件脚本加载失败");
    }
    return resolveWidgetExport(evalWidgetPack(res.result));
  }).catch((error) => {
    resolved.delete(url);
    throw error;
  });
  resolved.set(url, pending);
  return pending;
}
