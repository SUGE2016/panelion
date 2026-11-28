#!/usr/bin/env node

/**
 * 新建独立 widget 工程：packages/widgets/<Name>/
 *
 *   npm run create -- DemoClock
 *   npm run create -- DemoClock --runtime=vue3
 *   npm run create -- DemoClock --runtime=react
 */
const fs = require("fs");
const path = require("path");

const { writeGlyphIcon } = require("./png-icon");

const projectRoot = path.resolve(__dirname, "../..");
const widgetsRoot = path.join(projectRoot, "packages/widgets");
const RUNTIMES = ["vue2", "vue3", "react"];

function parseArgs(argv) {
  const result = { _: [] };
  for (let i = 0; i < argv.length; i += 1) {
    const raw = argv[i];
    if (!raw.startsWith("--")) {
      result._.push(raw);
      continue;
    }
    const eq = raw.indexOf("=");
    const key = raw.slice(2, eq > -1 ? eq : undefined);
    const inline = eq > -1 ? raw.slice(eq + 1) : undefined;
    const next = argv[i + 1];
    const value =
      inline !== undefined ? inline : next && !next.startsWith("--") ? next : true;
    result[key] = value;
    if (inline === undefined && value === next) i += 1;
  }
  return result;
}

function toKebab(name) {
  return String(name)
    .replace(/_/g, "-")
    .replace(/([a-z0-9])([A-Z])/g, "$1-$2")
    .toLowerCase();
}

function assertName(name) {
  if (!/^[A-Za-z][A-Za-z0-9_]*$/.test(name)) {
    throw new Error("名称须是 PascalCase，例如 DemoClock、ScanCode");
  }
}

const STYLE = `.kb-widget {
  width: 100%;
  height: 100%;
  box-sizing: border-box;
  padding: 16px;
}
header {
  font-size: 16px;
}
p {
  font-size: 13px;
}`;

function vueSource(name) {
  return `<template>
  <section class="kb-widget">
    <header>{{ title }}</header>
    <p>{{ line }}</p>
  </section>
</template>

<script>
function host() {
  return window.widgetHost || {};
}

export default {
  name: "${name}",
  props: {
    id: { type: String, default: "" },
    title: { type: String, default: "${name}" },
  },
  data() {
    return { line: "" };
  },
  created() {
    const api = host();
    this.line = api.version ? "host v" + api.version : "无宿主";
  },
  methods: {
    emit(name, payload) {
      const api = host();
      if (api.emit) api.emit({ scope: "widget", id: this.id, name, payload });
    },
  },
};
</script>

<style scoped>
${STYLE}
</style>
`;
}

function reactSource(name) {
  return `import { useEffect, useState } from "react";

function host() {
  return window.widgetHost || {};
}

export default function ${name}({ title = "${name}" }) {
  const [line, setLine] = useState("");
  useEffect(() => {
    const api = host();
    setLine(api.version ? "host v" + api.version : "无宿主");
  }, []);
  return (
    <section
      className="kb-widget"
      style={{ width: "100%", height: "100%", boxSizing: "border-box", padding: 16 }}
    >
      <header style={{ fontSize: 16 }}>{title}</header>
      <p style={{ fontSize: 13 }}>{line}</p>
    </section>
  );
}
`;
}

function widgetJson(name, tag, runtime, kind, entry) {
  return `${JSON.stringify({
    name,
    tag,
    runtime,
    kind,
    version: "v1.0.0",
    description: name,
    entry,
    icon: "icon.png",
    emits: [],
    listens: [{ name: "refresh" }, { name: "data" }],
  }, null, 2)}\n`;
}

function projectReadme(name, tag, runtime) {
  return `# ${name}

独立 widget 工程。\`widget.json\` 必须声明 \`runtime\`（${runtime}）。约定：Custom Element \`${tag}\` + \`window.widgetHost\`，不要用 \`this.$widget\`。

\`\`\`bash
npm run build -- --include=${name}
\`\`\`

产物 \`dist/import/${name}.js\` 上传元件管理。
`;
}

function main() {
  const args = parseArgs(process.argv.slice(2));
  const name = args._[0];
  if (!name || args.help === true) {
    process.stdout.write(
      "用法：npm run create -- <Name> [--runtime=vue2|vue3|react] [--kind=core]\n"
    );
    process.exit(name ? 0 : 1);
  }

  assertName(name);
  const runtime = typeof args.runtime === "string" ? args.runtime : "vue2";
  const kind = typeof args.kind === "string" ? args.kind : "core";
  if (RUNTIMES.indexOf(runtime) < 0) {
    throw new Error(`runtime 仅支持 ${RUNTIMES.join(" / ")}`);
  }

  const dir = path.join(widgetsRoot, name);
  if (fs.existsSync(dir)) {
    throw new Error(`已存在：${path.relative(projectRoot, dir)}`);
  }

  const tag = `kb-${toKebab(name)}`;
  const entry = runtime === "react" ? `src/${name}.jsx` : `src/${name}.vue`;
  fs.mkdirSync(path.join(dir, "src"), { recursive: true });
  fs.writeFileSync(path.join(dir, "widget.json"), widgetJson(name, tag, runtime, kind, entry));
  writeGlyphIcon(path.join(dir, "icon.png"), "B", "default");
  fs.writeFileSync(path.join(dir, "README.md"), projectReadme(name, tag, runtime));
  fs.writeFileSync(
    path.join(dir, entry),
    runtime === "react" ? reactSource(name) : vueSource(name)
  );

  process.stdout.write(
    `已创建 ${path.relative(projectRoot, dir)}（${runtime}）\n  打包：npm run build -- --include=${name}\n`
  );
}

try {
  main();
} catch (error) {
  process.stderr.write(`${error.message || error}\n`);
  process.exit(1);
}
