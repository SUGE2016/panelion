import { expect } from "chai";
import Vuex from "vuex";
import { widgetVuex } from "../../src/util/widgetVuex";

describe("standalone Vue 2 widget selectors", () => {
  const legacy = widgetVuex(Vuex);
  const fields = legacy.mapState({
    props: state => state.widgets.pageDataProperties,
    live: state => state.widgets.editorLive,
    pages: state => state.widgets.pageList,
  });
  let previous;

  beforeEach(() => {
    previous = window.widgetHost;
    window.widgetHost = { getProperties: id => id === "a" ? { value: 17 } : null };
  });
  afterEach(() => { window.widgetHost = previous; });

  it("provides a fresh snapshot for this instance without installing a store", () => {
    const instance = { id: "a" };
    const props = fields.props.call(instance);
    expect(props).to.deep.equal({ a: { value: 17 } });
    props.a.value = 0;
    expect(fields.props.call(instance).a.value).to.equal(17);
    expect(fields.props.call({ id: "other" })).to.deep.equal({});
    expect(fields.live.call(instance)).to.equal(false);
    expect(fields.pages.call(instance)).to.deep.equal([]);
    expect(instance).not.to.have.property("$store");
  });

  it("preserves normal selectors and leaves Vuex itself untouched", () => {
    const instance = { $store: { state: { widgets: { editorLive: true } } } };
    expect(fields.live.call(instance)).to.equal(true);
    expect(legacy.mapState).not.to.equal(Vuex.mapState);
    expect(legacy.Store).to.equal(Vuex.Store);
  });
});
