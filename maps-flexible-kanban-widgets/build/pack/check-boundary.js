#!/usr/bin/env node
/**
 * 元件边界检查：元件只许通过 host（emit / listen / getProperties / openPage）和宿主说话，
 * 不许自己拉接口、翻 store、读 window._config、写死 URL。
 *
 * - packages/core、packages/widgets、packages/industry：零容忍，命中即失败。
 * - packages/customer/<pkg>：按 boundary-baseline.json 里的存量计数只许减不许增（ratchet）。
 *
 * 用法：node build/pack/check-boundary.js [--update-baseline]
 * `npm run build` 会先跑这一步；不过关不出包。
 */
const fs = require("fs");
const path = require("path");

const root = path.resolve(__dirname, "../..");
const packagesDir = path.join(root, "packages");
const baselinePath = path.join(__dirname, "boundary-baseline.json");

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

const STRICT = ["core", "widgets", "industry"];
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

function tierOf(rel) {
  const [top, second] = rel.split(path.sep);
  if (STRICT.includes(top)) return { strict: true, key: top };
  if (top === "customer") return { strict: false, key: `customer/${second}` };
  return { strict: true, key: top };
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
  const update = process.argv.includes("--update-baseline");
  const hits = scan();
  const counts = {};
  const strictHits = [];
  for (const h of hits) {
    const tier = tierOf(h.rel);
    if (tier.strict) strictHits.push(h);
    else counts[tier.key] = (counts[tier.key] || 0) + 1;
  }

  if (update) {
    fs.writeFileSync(baselinePath, JSON.stringify(counts, null, 2) + "\n");
    console.log("boundary-baseline.json 已更新:", counts);
  }

  let failed = false;
  if (strictHits.length) {
    failed = true;
    console.error(`\n[boundary] 内建 / CE 元件越界 ${strictHits.length} 处（零容忍）：`);
    for (const h of strictHits) console.error(`  ${h.rel}:${h.line}  [${h.rule}] ${h.why}\n      ${h.text}`);
  }

  const baseline = fs.existsSync(baselinePath) ? JSON.parse(fs.readFileSync(baselinePath, "utf8")) : {};
  const keys = new Set([...Object.keys(baseline), ...Object.keys(counts)]);
  const rows = [];
  for (const k of [...keys].sort()) {
    const now = counts[k] || 0;
    const was = baseline[k];
    const grew = was === undefined ? now > 0 : now > was;
    rows.push(`  ${k.padEnd(18)} ${String(now).padStart(4)}  (基线 ${was === undefined ? "-" : was})${grew ? "  ← 新增越界" : ""}`);
    if (grew && !update) {
      failed = true;
      const tierHits = hits.filter((h) => tierOf(h.rel).key === k);
      console.error(`\n[boundary] ${k} 越界从 ${was === undefined ? 0 : was} 涨到 ${now}，客户包只许减不许增：`);
      for (const h of tierHits) console.error(`  ${h.rel}:${h.line}  [${h.rule}]`);
    }
  }
  console.log("\n[boundary] 客户包存量（待解耦）：\n" + rows.join("\n"));

  if (failed) {
    console.error("\n[boundary] 不通过。规则见 README「元件与接口的边界」。");
    process.exit(1);
  }
  console.log("[boundary] 通过。");
}

if (require.main === module) main();
module.exports = { scan, RULES };
