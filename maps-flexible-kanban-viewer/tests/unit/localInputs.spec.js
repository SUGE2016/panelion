import { expect } from "chai";
import Vue from "vue";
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
