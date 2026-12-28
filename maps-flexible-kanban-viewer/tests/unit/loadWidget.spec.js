import Vue from "vue";
import LegacyVue from "../../legacy-runtime/node_modules/vue/dist/vue.runtime.esm.js";
import { expect } from "chai";
import AsyncComponent from "../../src/views/other/AsyncComponent.vue";
import { ensureRuntime, loadWidget, evalWidgetPack, resolveWidgetExport, createCeHost } from "../../src/util/loadWidget";

describe("widget loading contract", () => {
  it("keeps the real Vue 3 shell distinct from the runtime-only Vue 2 bundle", () => {
    expect(Vue.configureCompat).to.be.a("function");
    expect(LegacyVue.version).to.match(/^2[.]/);
    expect(LegacyVue.compile).to.equal(undefined);
  });

  it("rejects an empty or malformed downloaded script", () => {
    expect(() => evalWidgetPack("")).to.throw();
    expect(() => evalWidgetPack("<html>upstream error</html>")).to.throw();
  });

  it("rejects exports without the required custom-element contract", async () => {
    for (const exported of [{}, { format: "custom-element", tag: "demo-widget", runtime: "unknown" }]) {
      let error;
      try { await resolveWidgetExport(exported); } catch (caught) { error = caught; }
      expect(error).to.be.instanceOf(Error);
    }
  });

  it("isolates editor property mutations from the shared widget export", () => {
    const exported = { properties: [{ name: "label", value: "original" }] };
    const host = createCeHost("demo-widget", exported);
    const first = host.methods.getEditComponents.call({ $options: host });
    first[0].value = "changed";
    expect(exported.properties[0].value).to.equal("original");
  });
});

describe("widget replacement", () => {
  let installedVue;
  beforeEach(() => {
    installedVue = window.vue;
    window.vue = LegacyVue;
  });
  afterEach(() => {
    window.vue = installedVue;
  });
  const pack = (tag) => ({
    code: 0,
    result: JSON.stringify({ format: "custom-element", runtime: "vue2", tag }),
  });

  it("releases rejected downloads and deduplicates in-flight loads", async () => {
    const url = "/retry.js";
    const failed = loadWidget(url, () => Promise.reject(new Error("offline")));
    expect(loadWidget(url, () => null)).to.equal(failed);
    expect(await failed.catch((e) => e.message)).to.equal("offline");
    const host = await loadWidget(url, () => pack("demo-retry"));
    expect(host.widgetExport.tag).to.equal("demo-retry");
  });

  it("allows a fresh runtime request after a network error", async () => {
    const previous = window.widgetHost;
    window.widgetHost = {};
    try {
      const first = ensureRuntime("vue3");
      const selector = 'script[data-runtime="vue3"]';
      const script = document.querySelector(selector);
      script.onerror();
      expect(await first.catch((e) => e.message)).to.include("vue3");
      expect(document.querySelector(selector)).to.equal(null);
      const next = ensureRuntime("vue3");
      expect(document.querySelector(selector)).not.to.equal(script);
      window.Vue3 = {};
      document.querySelector(selector).onload();
      await next;
      document.querySelector(selector).remove();
    } finally {
      delete window.Vue3;
      window.widgetHost = previous;
    }
  });

  it("keeps the current instance on error and drops stale completions", async () => {
    const events = [];
    const previous = window.widgetHost;
    window.widgetHost = { unlisten(id) { events.push(id); } };
    let finish;
    const old = new Promise((resolve) => { finish = resolve; });
    const vm = {
      generation: 0, mode: "previous", $attrs: { id: "demo" },
      $api: { getImgBase: (url) => url === "old" ? old : url === "bad" ? null : pack("demo-current") },
      $nextTick() { events.push("destroy"); },
    };
    AsyncComponent.watch.registrationKey.handler.call(vm);
    const change = AsyncComponent.watch.source.handler.bind(vm);
    try {
      expect(AsyncComponent.computed.source.call({ url: "x?id=1", revision: "2" })).to.equal("x?id=1&v=2");
      await change("bad");
      expect(vm.mode).to.equal("previous");
      const stale = change("old");
      await change("new");
      finish(pack("demo-stale"));
      await stale;
      expect(vm.mode.widgetExport.tag).to.equal("demo-current");
      expect(events).to.deep.equal(["destroy", "demo"]);
    } finally {
      AsyncComponent.beforeDestroy.call(vm);
      window.widgetHost = previous;
    }
  });
});
