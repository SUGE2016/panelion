/**
 * 打包用名称 / 描述 / 图标 / 组别。id 是文件名，name 是 Manager 元件名称。
 * 组别与 packages 分包对齐。
 */
const GROUPS = {
  B: { name: "基础元件", comment: "通用内置件（B_*）" },
};

const CATALOG = {
  B_Card: { id: "B_Card", name: "基础卡片", description: "通用卡片容器", glyph: "card", tone: "B" },
  Select: { id: "Select", name: "选择器", description: "下拉选择", glyph: "select", tone: "B" },
  B_Iframe: { id: "B_Iframe", name: "基础嵌套页", description: "通用内嵌页面", glyph: "iframe", tone: "B" },
  B_Table: { id: "B_Table", name: "基础表格", description: "数据表格", glyph: "table", tone: "B" },
  B_DateTimePicker: { id: "B_DateTimePicker", name: "基础时间选择", description: "日期时间选择", glyph: "datetime", tone: "B" },
  B_Switch: { id: "B_Switch", name: "基础开关", description: "开关切换", glyph: "switch", tone: "B" },




};

function inferTone(id) {
  if (id.indexOf("B_") === 0) return "B";
  return "default";
}

function inferGlyph(id) {
  const key = id.toLowerCase();
  if (key.indexOf("table") >= 0) return "table";
  if (key.indexOf("chart") >= 0 || key.indexOf("bar") >= 0) return "chart";
  if (key.indexOf("line") >= 0) return "line";
  if (key.indexOf("pie") >= 0 || key.indexOf("donut") >= 0) return "pie";
  if (key.indexOf("clock") >= 0 || key.indexOf("time") >= 0) return "clock";
  if (key.indexOf("hub") >= 0) return "hub";
  if (key.indexOf("search") >= 0) return "search";
  if (key.indexOf("scan") >= 0) return "scan";
  if (key.indexOf("light") >= 0) return "light";
  if (key.indexOf("menu") >= 0) return "menu";
  if (key.indexOf("card") >= 0 || key.indexOf("kpi") >= 0) return "kpi";
  if (key.indexOf("heat") >= 0) return "heatmap";
  if (key.indexOf("filter") >= 0 || key.indexOf("funnel") >= 0) return "filter";
  if (key.indexOf("image") >= 0) return "image";
  if (key.indexOf("list") >= 0 || key.indexOf("feed") >= 0) return "list";
  if (key.indexOf("button") >= 0) return "button";
  if (key.indexOf("title") >= 0 || key.indexOf("header") >= 0) return "title";
  if (key.indexOf("gauge") >= 0 || key.indexOf("radar") >= 0) return "gauge";
  if (key.indexOf("iframe") >= 0) return "iframe";
  if (key.indexOf("select") >= 0) return "select";
  if (key.indexOf("switch") >= 0) return "switch";
  return "default";
}

function lookup(key) {
  if (CATALOG[key]) return Object.assign({}, CATALOG[key]);
  return {
    id: key,
    name: key,
    description: key,
    glyph: inferGlyph(key),
    tone: inferTone(key),
  };
}

const LIFE = { name: "init", kind: "lifecycle" };
const ACTION = (name) => ({ name, kind: "action" });
const LISTENS = [{ name: "refresh" }, { name: "data" }];

const EVENTS = {
  B_Card: { emits: [LIFE, ACTION("click")], listens: LISTENS },
  Select: { emits: [LIFE, ACTION("change")], listens: [{ kind: "inbound" }] },
  B_Iframe: { emits: [], listens: LISTENS },
  B_Table: { emits: [LIFE, ACTION("rowClick"), ACTION("selection")], listens: LISTENS },
  B_DateTimePicker: { emits: [ACTION("change")], listens: LISTENS },
  B_Switch: { emits: [ACTION("change")], listens: LISTENS },
};

function catalogEvents(id) {
  if (EVENTS[id]) return EVENTS[id];
  return { emits: [], listens: LISTENS };
}

function decorateWidget(widget) {
  const fromFile = require("path").basename(widget.file, require("path").extname(widget.file));
  const entry = lookup(widget.name) || lookup(fromFile);
  const resolved = entry.id ? entry : lookup(fromFile);
  widget.packName = resolved.id || widget.name;
  widget.name = resolved.name || widget.packName;
  widget.description = widget.description || resolved.description || widget.packName;
  widget.glyph = resolved.glyph || inferGlyph(widget.packName);
  widget.tone = resolved.tone || inferTone(widget.packName);
  widget.group = widget.group || (GROUPS[widget.tone] || GROUPS.B).name;
  const fromJson = {
    emits: Array.isArray(widget.emits) ? widget.emits : null,
    listens: Array.isArray(widget.listens) ? widget.listens : null,
  };
  const fallback = catalogEvents(widget.packName);
  widget.emits = fromJson.emits || fallback.emits;
  widget.listens = fromJson.listens || fallback.listens;
  return widget;
}

module.exports = { CATALOG, GROUPS, EVENTS, catalogEvents, decorateWidget, lookup };
