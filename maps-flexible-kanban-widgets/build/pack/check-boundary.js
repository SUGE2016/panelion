#!/usr/bin/env node
/**
 * 元件边界检查：元件只许通过 host（emit / listen / getProperties / openPage）和宿主说话，
 * 不许自己拉接口、翻 store、读 window._config、写死 URL。
 *
 * All packaged components follow the same host API contract.
 */
const fs = require("fs");
const path = require("path");

const root = path.resolve(__dirname, "../..");
const packagesDir = path.join(root, "packages");

const RULES = [
  { id: "window._config", re: /window\._config\b/, why: "客户配置不许元件直读；要什么写进属性" },
  { id: "$widget.service", re: /\$widget\.service\b/, why: "元件不拉接口；走 emit → handler → 结果" },
  { id: "host.service", re: /\b(widgetHost|host)\.service\b/, why: "host.service 已删" },
  { id: "host.store", re: /\b(widgetHost|host)\.store\b/, why: "store 不对元件开放；用 host.getProperties(id)" },
  { id: "$store", re: /\$store\b/, why: "元件不翻宿主 store" },
  { id: "vuex map*", re: /\bmap(State|Getters|Mutations|Actions)\b/, why: "元件不翻宿主 store" },
  { id: "axios", re: /\baxios\b/, why: "元件不拉接口" },
  { id: "fetch(", re: /\bfetch\s*\(/, why: "元件不拉接口" },
  { id: "XMLHttpRequest", re: /\bXMLHttpRequest\b/, why: "元件不拉接口" },
  { id: "/widgets/event", re: /\/widgets\/event\b/, why: "旧 HTTP 发事件通道已删；用 hostBridge.emitEvent" },
  { id: "hardcoded url", re: /["'`]https?:\/\/(?!www\.w3\.org)[^"'`\s]+/, why: "地址不许写死；属性或 handler 给" },
];

const SKIP_DIRS = new Set(["node_modules", "tests", "__tests__", "dist"]);
const EXT = new Set([".vue", ".js", ".ts"]);

function walk(dir, out) {
  for (const name of fs.readdirSync(dir)) {
    if (SKIP_DIRS.has(name)) continue;
    const p = path.join(dir, name);
    const st = fs.statSync(p);
    if (st.isDirectory()) walk(p, out);
    else if (EXT.has(path.extname(name))) out.push(p);
  }
  return out;
}

function scan() {
  const hits = [];
  for (const file of walk(packagesDir, [])) {
    const rel = path.relative(packagesDir, file);
    const lines = fs.readFileSync(file, "utf8").split("\n");
    lines.forEach((line, i) => {
      const t = line.trim();
      if (t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")) return;
      for (const rule of RULES) {
        if (rule.re.test(line)) hits.push({ rel, line: i + 1, rule: rule.id, why: rule.why, text: t.slice(0, 100) });
      }
    });
  }
  return hits;
}

function main() {
  if (fs.existsSync(path.join(packagesDir, "customer"))) {
    console.error("[boundary] Private extensions must be built outside the public package tree.");
    process.exit(1);
  }
  const hits = scan();
  if (hits.length) {
    for (const h of hits) console.error('  ' + h.rel + ':' + h.line + ' [' + h.rule + '] ' + h.why);
    process.exit(1);
  }
  console.log("[boundary] OK");
}

if (require.main === module) main();
module.exports = { scan, RULES };
