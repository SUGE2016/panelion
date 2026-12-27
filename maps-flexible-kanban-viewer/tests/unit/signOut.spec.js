import { expect } from "chai";
import { notifySignedOut } from "../../src/util/autoLogin";

describe("viewer sign-out", () => {
  const previous = window._config;
  const warn = global.console.warn;
  afterEach(() => {
    window._config = previous;
    global.console.warn = warn;
  });

  it("accepts legacy configurations and invokes the deployment hook without credentials", async () => {
    for (const config of [undefined, {}, { onSignedOut: "disabled" }]) {
      window._config = config;
      await notifySignedOut();
    }
    const calls = [];
    window._config = { onSignedOut: async (...args) => calls.push(args) };
    await notifySignedOut();
    expect(calls).to.deep.equal([[]]);
  });

  it("isolates synchronous and asynchronous errors without logging details", async () => {
    const warnings = [];
    global.console.warn = message => warnings.push(message);
    const fail = () => { throw new Error("private"); };
    for (const callback of [fail, async () => fail()]) {
      window._config = { onSignedOut: callback };
      await notifySignedOut();
    }
    expect(warnings).to.have.length(2);
    expect(warnings.join()).not.to.include("private");
  });
});
