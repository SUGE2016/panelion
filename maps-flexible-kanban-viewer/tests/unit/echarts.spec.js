import { expect } from "chai";
import * as echarts from "echarts";

describe("widget chart runtime", () => {
  const getContext = window.HTMLCanvasElement.prototype.getContext;
  beforeEach(() => {
    // jsdom has no canvas backend. Use the SVG renderer's text measurement fallback.
    window.HTMLCanvasElement.prototype.getContext = () => null;
  });
  afterEach(() => {
    window.HTMLCanvasElement.prototype.getContext = getContext;
  });

  it("renders a bar chart and updates the published category labels", () => {
    const chart = echarts.init(null, null, { renderer: "svg", ssr: true, width: 480, height: 260 });
    try {
      chart.setOption({
        animation: false,
        xAxis: { type: "category", data: ["Line A"] },
        yAxis: { type: "value" },
        series: [{ type: "bar", data: [7] }],
      });
      expect(chart.renderToSVGString()).to.contain("Line A");
      chart.setOption({ xAxis: { data: ["Line B"] }, series: [{ data: [14] }] });
      expect(chart.renderToSVGString()).to.contain("Line B").and.not.contain("Line A");
    } finally {
      chart.dispose();
    }
  });
});
