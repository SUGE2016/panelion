import { expect } from "chai";
import { ensureWidgetLibraries, widgetLibraries } from "../../src/util/widgetLibraries";

describe("optional widget libraries", () => {
  const legacy = { tag: "kb-probe", install() { return [this.$echarts, window.X6]; } };

  it("recognizes legacy references without executing install", () => {
    expect(widgetLibraries(legacy)).to.deep.equal(["echarts", "x6"]);
    expect(widgetLibraries({ install() { return this["$echarts"]; } })).to.deep.equal(["echarts"]);
    expect(widgetLibraries({ install() { return window["X6"]; } })).to.deep.equal(["x6"]);
    expect(widgetLibraries({ name: "X6", install() { return "X60"; } })).to.deep.equal([]);
  });

  it("uses an explicit list including empty ahead of configuration and detection", () => {
    const config = { "kb-probe": ["x6"] };
    expect(widgetLibraries(legacy, config)).to.deep.equal(["x6"]);
    expect(widgetLibraries({ ...legacy, libraries: [] }, config)).to.deep.equal([]);
    expect(widgetLibraries({ ...legacy, libraries: ["echarts", "echarts"] }, config))
      .to.deep.equal(["echarts"]);
    expect(widgetLibraries({ tag: "kb-other" }, config)).to.deep.equal([]);
  });

  it("loads shared controls only for Vue 3 and retries after a failed download", async () => {
    const original = window.PanelionControls;
    const pack = { runtime: "vue3", libraries: ["el-table", "el-table"] };
    const calls = [];
    try {
      delete window.PanelionControls;
      expect(await ensureWidgetLibraries(pack).catch(e => e.message)).to.include("Vue 3");
      window.PanelionControls = {
        async load(name) {
          calls.push(name);
          if (calls.length === 1) throw new Error("offline");
        },
      };
      const legacy = { ...pack, runtime: "vue2" };
      expect(await ensureWidgetLibraries(legacy).catch(e => e.message)).to.include("Vue 3");
      expect(await ensureWidgetLibraries(pack).catch(e => e.message)).to.equal("offline");
      await ensureWidgetLibraries(pack);
      expect(calls).to.deep.equal(["el-table", "el-table"]);
    } finally {
      if (original === undefined) delete window.PanelionControls;
      else window.PanelionControls = original;
    }
  });

  it("rejects arbitrary URLs and malformed declarations", () => {
    for (const libraries of ["x6", ["unknown"], ["x6", "https://example.org/script.js"]]) {
      expect(() => widgetLibraries({ libraries })).to.throw(/libraries/);
    }
  });
});
