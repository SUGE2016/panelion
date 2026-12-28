// Published packs run their bundled code in install(). Older versions have no
// dependency list. A deployment may specify one by tag for indirect references.
export function widgetLibraries(pack, configured = window._config?.widgetLibraries) {
  const declared = pack.libraries ?? configured?.[pack.tag];
  if (declared !== undefined) {
    if (!Array.isArray(declared) || declared.some(name => name !== "echarts" && name !== "x6")) {
      throw new Error("元件 libraries 仅支持 echarts 和 x6");
    }
    return [...new Set(declared)];
  }
  if (typeof pack.install !== "function") return [];
  const source = Function.prototype.toString.call(pack.install);
  const libraries = [];
  if (/\$echarts\b|\bwindow\.echarts\b/.test(source)) libraries.push("echarts");
  if (/\bX6\b/.test(source)) libraries.push("x6");
  return libraries;
}

// Webpack shares concurrent imports and clears failed chunk requests for retry.
export async function ensureWidgetLibraries(pack) {
  await Promise.all(widgetLibraries(pack).map(async name => {
    if (name === "echarts") {
      const charts = await import(/* webpackChunkName: "widget-echarts" */ "echarts");
      window.echarts = charts;
      const legacy = window.widgetHost?.Vue || window.vue;
      if (legacy) legacy.prototype.$echarts = charts;
      if (window.legacyBus) window.legacyBus.$echarts = charts;
    } else {
      const [x6] = await Promise.all([
        import(/* webpackChunkName: "widget-x6" */ "@antv/x6"),
        import(/* webpackChunkName: "widget-x6" */ "@antv/x6-vue-shape"),
      ]);
      window.X6 = x6;
    }
  }));
}
