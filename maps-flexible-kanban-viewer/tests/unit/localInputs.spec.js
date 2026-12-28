import { expect } from "chai";
import Vue from "vue";
import LegacyVue from "../../legacy-runtime/node_modules/vue/dist/vue.runtime.esm.js";
import AsyncComponent from "../../src/views/other/AsyncComponent.vue";
import { loadWidget } from "../../src/util/loadWidget";
import { installHost, registerWidget, unregisterWidget } from "../../src/util/host";

describe("declarative local widget inputs", () => {
  let host, previous, requests, store;
  const rule = { source: "source", event: "change", port: "in", mode: "value", replay: true };
  const event = { id: "source", name: "change" };
  const port = { id: "target", name: "in" };
  const mount = (rules = [rule], pageId = "page") => registerWidget("target", {
    pageId, emits: ["commit"], listens: ["in"], localInputs: rules,
  });
  const source = () => registerWidget("source", { pageId: "page", emits: ["change", "click"], listens: ["in"] });
  beforeEach(() => {
    previous = window.widgetHost;
    requests = [];
    store = { state: { widgets: { pageEvent: {} } } };
    host = installHost({ Vue, bus: new Vue(), store, widget: {
      service: { request: async (r) => requests.push(r) },
    } });
    source();
    mount();
  });
  afterEach(() => {
    ["source", "target", "other"].forEach(unregisterWidget);
    window.widgetHost = previous;
  });

  it("limits refresh and fullscreen requests to registered change sources", () => {
    const calls = [];
    ["page_refresh", "other_refresh", "fullScreen", "exitScreen"].forEach((key) => {
      host.on(key, (value) => calls.push([key, value]));
    });
    host.refreshPage("source", [10, 20]);
    host.setFullscreen("source", true);
    host.setFullscreen("source", false);
    host.setFullscreen("source", "false");
    unregisterWidget("source");
    for (const id of ["source", "target", "missing"]) {
      host.refreshPage(id, [30, 40]);
      host.setFullscreen(id, true);
    }
    expect(calls).to.deep.equal([
      ["page_refresh", [10, 20]], ["fullScreen", undefined], ["exitScreen", undefined],
    ]);
    expect(requests).to.have.length(0);
  });

  it("preserves local inputs across script loads and isolates reused component IDs", async () => {
    const installed = window.vue;
    window.vue = LegacyVue;
    const request = async () => ({
      code: 0,
      result: JSON.stringify({ format: "custom-element", runtime: "vue2", tag: "local-probe" }),
    });
    const Probe = Vue.extend({
      ...AsyncComponent,
      beforeCreate() { this.$api = { getImgBase: request }; },
    });
    const parent = new Vue({
      data: { pageId: "page", revision: 1 },
      render(h) {
        return h(Probe, {
          attrs: { id: "target", pageId: this.pageId },
          props: { url: "/local-probe", revision: this.revision, localInputs: [rule], listens: ["in"] },
        });
      },
    }).$mount();
    const values = [];
    const receive = ({ value }) => values.push(value);
    try {
      await loadWidget("/local-probe?v=1", request);
      await Vue.nextTick();
      host.on(port, receive);
      host.emit(event, "initial");
      expect(values).to.deep.equal(["initial"]);
      host.off(port, receive);
      parent.revision++;
      await Vue.nextTick();
      await loadWidget("/local-probe?v=2", request);
      await Vue.nextTick();
      await Vue.nextTick();
      host.on(port, receive);
      host.emit(event, "reloaded");
      expect(values).to.deep.equal(["initial", "initial", "reloaded"]);
      host.off(port, receive);
      parent.pageId = "another";
      await Vue.nextTick();
      host.on(port, receive);
      host.emit(event, "wrong page");
      expect(values).to.have.length(3);
      host.off(port, receive);
      mount();
      host.listen("target", ["still-active"]);
      parent.$destroy();
      expect(host.listeners("still-active")).to.deep.equal(["target"]);
    } finally {
      window.vue = installed;
      parent.$destroy();
    }
  });

  it("copies committed values, isolates consumers and prevents echoed events", () => {
    const values = [];
    let echoed = 0;
    host.on({ id: "target", name: "commit" }, () => echoed++);
    host.on(port, ({ value }) => {
      value[0] = "local";
      host.emit({ id: "target", name: "commit" });
    });
    host.on(port, ({ value }) => values.push(value));
    const input = [0, false, ""];
    host.setValue("source", input);
    host.emit(event);
    expect(values).to.deep.equal([[0, false, ""]]);
    expect(input[0]).to.equal(0);
    expect(echoed).to.equal(0);
    expect(requests).to.have.length(0);
  });

  it("hydrates only the last committed value, forgets removed instances and detaches subscriptions", () => {
    unregisterWidget("target");
    host.setValue("source", "saved");
    host.emit(event);
    host.setValue("source", "draft");
    mount();
    const values = [];
    const receive = ({ value }) => values.push(value);
    host.on(port, receive);
    host.on(port, receive);
    host.emit(event, 0);
    host.emit(event, false);
    host.emit(event, "");
    host.off(port, receive);
    host.emit(event, "later");
    unregisterWidget("source");
    source();
    host.on(port, receive);
    unregisterWidget("target");
    host.emit(event, "gone");
    expect(values).to.deep.equal(["saved", 0, false, ""]);
  });

  it("rejects foreign pages, undeclared ports, self links and ambiguous writers", () => {
    const results = [];
    for (const rules of [[rule, rule], [{ ...rule, port: "unknown" }], [{ ...rule, mode: "script" }],
      [{ ...rule, source: "target", event: "commit" }]]) {
      mount(rules);
      host.on(port, (data) => results.push(data));
      host.on({ id: "target", name: "unknown" }, (data) => results.push(data));
      host.emit(event, 1);
      host.emit({ id: "target", name: "commit" }, 2);
    }
    mount([rule], "other");
    host.on(port, (data) => results.push(data));
    host.emit(event, 3);
    expect(results).to.deep.equal([]);
  });

  it("does not detach a replacement when an old registration is released", () => {
    const release = source();
    source();
    release();
    const values = [];
    host.on(port, data => values.push(data.value));
    host.emit(event, "current");
    host.off(port);
    host.emit(event, "detached");
    expect(values).to.deep.equal(["current"]);
  });

  it("delivers a click once, never replays it, and breaks signal cycles", () => {
    const signal = { source: "source", event: "click", port: "in", mode: "signal" };
    const click = { id: "source", name: "click" };
    mount([signal]);
    registerWidget("source", { pageId: "page", emits: ["click"], listens: ["in"],
      localInputs: [{ ...signal, source: "target", event: "commit" }] });
    host.emit(click);
    let actions = 0;
    host.on(port, () => { actions++; host.emit({ id: "target", name: "commit" }); });
    host.on({ id: "source", name: "in" }, () => host.emit(click));
    expect(actions).to.equal(0);
    host.emit(click);
    expect(actions).to.equal(1);
    expect(requests).to.have.length(0);
  });
});
