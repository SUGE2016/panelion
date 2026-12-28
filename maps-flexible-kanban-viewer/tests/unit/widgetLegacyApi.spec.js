import { expect } from "chai";
import { legacyWidgetApi } from "../../src/util/widgetLegacyApi";

describe("legacy runtime bridge", () => {
  it("reuses the host client and id generator for local calls", () => {
    const api = legacyWidgetApi({ $widget: { uuid: () => "id", service: config => config } });
    expect(api.uuid()).to.equal("id");
    const request = api.service({ url: "/widgets/event", method: "post", data: { value: 2 } });
    expect(request.url).to.equal(window.location.origin + "/widgets/event");
    expect(request.data.value).to.equal(2);
  });

  it("follows page callbacks replaced after the runtime loads", () => {
    const widget = { reload: null };
    const api = legacyWidgetApi({ $widget: widget });
    widget.reload = () => "next page";
    expect(api.reload()).to.equal("next page");
  });

  it("rejects external URLs before invoking the host client", async () => {
    let calls = 0;
    const api = legacyWidgetApi({ $widget: { service: () => calls++ } });
    for (const url of ["https://external.invalid/event", "//external.invalid/event"]) {
      const error = await api.service({ url }).catch(e => e);
      expect(error).to.be.an("error");
    }
    expect(calls).to.equal(0);
  });
});
