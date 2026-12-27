import { expect } from "chai";
import { reportWarning } from "@/util/diagnostics";
import events from "@/util/clientEvent/ClientEventManager";

describe("Viewer diagnostics", () => {
  let warnings, original;
  beforeEach(() => {
    warnings = [];
    original = global.console.warn;
    global.console.warn = (...args) => warnings.push(args);
  });
  afterEach(() => { global.console.warn = original; });

  it("reports only known messages and numeric HTTP errors", () => {
    const url = "/board?key=private";
    reportWarning(url);
    reportWarning("__proto__");
    reportWarning("request", url);
    reportWarning("request", 200);
    expect(reportWarning("request", 403)).to.equal("接口请求失败 HTTP 403");
    expect(warnings).to.deep.equal([
      ["[Panelion] 接口请求失败"],
      ["[Panelion] 接口请求失败"],
      ["[Panelion] 接口请求失败 HTTP 403"],
    ]);
  });

  it("keeps event names, errors and payloads private and continues dispatch", () => {
    const name = "private-event";
    const payload = { data: "private-data" };
    let delivered;
    const off = events.on(name, () => { throw new Error(payload.data); });
    const offNext = events.on(name, data => { delivered = data; });
    try {
      events.emit(name, payload);
      expect(delivered).to.equal(payload);
      expect(warnings).to.deep.equal([["[Panelion] 事件处理器执行失败"]]);
    } finally {
      off();
      offNext();
    }
  });
});
