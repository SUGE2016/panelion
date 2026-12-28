import { expect } from "chai";
import { signOut } from "../../src/util/autoLogin";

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
      await signOut({}, () => {});
    }
    const calls = [];
    window._config = { onSignedOut: async (...args) => calls.push(args) };
    await signOut({}, () => {});
    expect(calls).to.deep.equal([[]]);
  });

  it("clears the viewer before notifying the deployment even if revocation fails", async () => {
    global.console.warn = () => {};
    const fail = () => { throw new Error("offline"); };
    for (const logoutApi of [fail, async () => fail(), async () => {}]) {
      const order = [];
      window._config = { onSignedOut: () => order.push("host") };
      await signOut({ logoutApi }, async () => {
        await Promise.resolve();
        order.push("viewer");
      });
      expect(order).to.deep.equal(["viewer", "host"]);
    }
  });

  it("isolates synchronous and asynchronous errors without logging details", async () => {
    const warnings = [];
    global.console.warn = message => warnings.push(message);
    const fail = () => { throw new Error("private"); };
    for (const callback of [fail, async () => fail()]) {
      window._config = { onSignedOut: callback };
      await signOut({}, () => {});
    }
    expect(warnings).to.have.length(2);
    expect(warnings.join()).not.to.include("private");
  });
});
