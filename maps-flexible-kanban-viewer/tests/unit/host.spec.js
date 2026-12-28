import { expect } from "chai";
import { installHost, registerWidget, unregisterWidget } from "../../src/util/host";

describe("widget input lifecycle", () => {
  let previous;
  const storage = ["localStorage", "sessionStorage"];
  const descriptors = {};
  beforeEach(() => {
    previous = window.widgetHost;
    storage.forEach((name) => {
      descriptors[name] = Object.getOwnPropertyDescriptor(global, name);
      Object.defineProperty(global, name, { configurable: true, value: { getItem: () => null } });
    });
  });
  afterEach(() => {
    unregisterWidget("choice");
    unregisterWidget("confirm");
    window.widgetHost = previous;
    storage.forEach((name) => {
      if (descriptors[name]) Object.defineProperty(global, name, descriptors[name]);
      else delete global[name];
    });
  });

  it("keeps the Vue 3 shell separate from late and built-in Vue 2 runtimes", () => {
    const original = window.vue;
    const shell = Object.assign(function Shell() {}, { version: "3.5.46" });
    const legacy = Object.assign(function Legacy() {}, { version: "2.6.14" });
    try {
      delete window.vue;
      const compat = Object.assign(function Compat() {}, { version: "2.6.14-compat:3.5.46" });
      expect(installHost({ Vue: compat }).Vue).to.equal(undefined);
      const host = installHost({ Vue: shell });
      expect(host.Vue).to.equal(undefined);
      window.vue = legacy;
      expect(host.Vue).to.equal(legacy);
      const builtin = installHost({ Vue: legacy });
      delete window.vue;
      expect(builtin.Vue).to.equal(legacy);
    } finally {
      if (original === undefined) delete window.vue;
      else window.vue = original;
    }
  });

  it("requires fresh input after an id is reused and preserves other values", () => {
    const requests = [];
    const store = { state: { widgets: { pageEvent: {
      confirm_click: {
        handler: "workflow",
        target: { pageId: "page" },
        data: { inputs: { choice: "choice", count: "count" } },
      },
    } } } };
    const widget = { service: { request: async (request) => requests.push(request) } };
    const host = installHost({ store, widget });
    const input = { listens: [{ name: "in" }] };
    registerWidget("choice", input);
    registerWidget("confirm", { emits: ["click"] });
    host.listen("choice", "selection", "in");
    host.setValue("choice", "old");
    host.setValue("count", 0);
    const confirm = () => host.emit({ id: "confirm", name: "click" });
    confirm();
    expect(requests).to.have.length(1);

    unregisterWidget("choice");
    expect(host.listeners("selection")).to.deep.equal([]);
    expect(host.getValues()).to.deep.equal({ count: 0 });
    registerWidget("choice", input);
    expect(host.getValue("choice")).to.equal(undefined);
    confirm();
    expect(requests).to.have.length(1);

    host.setValue("choice", "new");
    confirm();
    expect(requests).to.have.length(2);
    expect(requests[1].data.data).to.deep.equal({ choice: "new", count: 0 });
  });
});
