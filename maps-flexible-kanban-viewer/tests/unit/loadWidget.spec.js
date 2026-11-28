import { expect } from "chai";
import { evalWidgetPack, resolveWidgetExport, createCeHost } from "../../src/util/loadWidget";

describe("widget loading contract", () => {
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
