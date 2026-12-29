#!/usr/bin/env node

const fs = require("fs");
const path = require("path");
const crypto = require("crypto");

const packModules = path.join(__dirname, "node_modules");
const webpack = require(path.join(packModules, "webpack"));
const rimraf = require(path.join(packModules, "rimraf"));
const { JSDOM } = require(path.join(packModules, "jsdom"));
const createWidgetWebpackConfig = require("./webpack.widget.config");
const { createRuntimeWebpackConfig } = require("./webpack.widget.config");
const { writeZip } = require("./write-zip");
const { decorateWidget, lookup } = require("./widget-catalog");
const { execFileSync } = require("child_process");
const { writeGlyphIcon } = require("../cli/png-icon");

const projectRoot = path.resolve(__dirname, "../..");
const RUNTIMES = ["vue3", "react"];

function assertRuntime(runtime, where) {
  if (runtime === "vue2") throw new Error(`${where} 为 Vue 2 源码，请使用旧版打包器或迁移到 Vue 3。已发布元件可直接加载。`);
  if (RUNTIMES.indexOf(runtime) < 0) {
    throw new Error(`${where} 必须声明 runtime：${RUNTIMES.join(" / ")}`);
  }
  return runtime;
}

function parseArgs(argv) {
  const result = {};
  for (let index = 0; index < argv.length; index += 1) {
    const raw = argv[index];
    if (!raw.startsWith("--")) continue;
    const equalAt = raw.indexOf("=");
    const key = raw.slice(2, equalAt > -1 ? equalAt : undefined);
    const inlineValue = equalAt > -1 ? raw.slice(equalAt + 1) : undefined;
    const next = argv[index + 1];
    const value =
      inlineValue !== undefined
        ? inlineValue
        : next && !next.startsWith("--")
        ? next
        : true;
    result[key] = value;
    if (inlineValue === undefined && value === next) index += 1;
  }
  return result;
}

function normalizePath(value) {
  return value.replace(/\\/g, "/");
}

function globToRegExp(pattern) {
  const input = normalizePath(pattern);
  let source = "^";
  for (let index = 0; index < input.length; index += 1) {
    const char = input[index];
    if (char === "*") {
      if (input[index + 1] === "*") {
        index += 1;
        if (input[index + 1] === "/") {
          index += 1;
          source += "(?:.*/)?";
        } else {
          source += ".*";
        }
      } else {
        source += "[^/]*";
      }
    } else if (char === "?") {
      source += "[^/]";
    } else {
      source += char.replace(/[|\\{}()[\]^$+?.]/g, "\\$&");
    }
  }
  return new RegExp(`${source}$`);
}

function matchesAny(relativeFile, patterns) {
  return patterns.some((pattern) => globToRegExp(pattern).test(relativeFile));
}

function walkVueFiles(rootDir, recursive) {
  const files = [];
  for (const item of fs.readdirSync(rootDir, { withFileTypes: true })) {
    const fullPath = path.join(rootDir, item.name);
    if (item.isDirectory()) {
      if (recursive) files.push(...walkVueFiles(fullPath, true));
    } else if (item.isFile() && item.name.endsWith(".vue") && item.name.indexOf(" ") < 0) {
      files.push(fullPath);
    }
  }
  return files;
}

function toKebab(name) {
  return String(name)
    .replace(/_/g, "-")
    .replace(/([a-z0-9])([A-Z])/g, "$1-$2")
    .toLowerCase();
}

function resolveProjectWidgets(sourceDir, includeNames, names) {
  const widgets = [];
  if (!fs.existsSync(sourceDir)) return widgets;
  for (const item of fs.readdirSync(sourceDir, { withFileTypes: true })) {
    if (!item.isDirectory()) continue;
    const jsonPath = path.join(sourceDir, item.name, "widget.json");
    if (!fs.existsSync(jsonPath)) continue;
    delete require.cache[require.resolve(jsonPath)];
    const meta = require(jsonPath);
    const name = meta.name || item.name;
    if (includeNames.size && !includeNames.has(name)) continue;
    if (names.has(name)) {
      throw new Error(`发现重复 Widget 名称：${name}`);
    }
    const file = path.resolve(sourceDir, item.name, meta.entry || `src/${name}.vue`);
    if (!fs.existsSync(file)) {
      throw new Error(`widget 入口不存在：${file}`);
    }
    if (meta.libraries !== undefined && (!Array.isArray(meta.libraries) ||
        meta.libraries.some(lib => lib !== "echarts" && lib !== "x6"))) {
      throw new Error(`${item.name}/widget.json 的 libraries 仅支持 echarts 和 x6`);
    }
    names.add(name);
    widgets.push({
      libraries: meta.libraries,
      name,
      file,
      relativeFile: normalizePath(path.relative(sourceDir, file)),
      sourceDir,
      runtime: assertRuntime(meta.runtime, `${item.name}/widget.json`),
      tag: meta.tag || `kb-${toKebab(name)}`,
      version: meta.version || "v1.0.0",
      description: meta.description || name,
      group: meta.group || "",
      properties: Array.isArray(meta.properties) ? meta.properties : [],
      iconFile: resolveIconFile(sourceDir, item.name, meta.icon),
      emits: Array.isArray(meta.emits) ? meta.emits : undefined,
      listens: Array.isArray(meta.listens) ? meta.listens : undefined,
    });
  }
  return widgets;
}

function resolveWidgets(config, includeNames) {
  const widgets = [];
  const names = new Set();
  const sources = Array.isArray(config.sources) ? config.sources : [];

  if (!sources.length) {
    throw new Error("widget-build.config.js 至少需要配置一个 sources 项。");
  }

  for (const source of sources) {
    const sourceConfig = typeof source === "string" ? { dir: source } : source;
    const sourceDir = path.resolve(projectRoot, sourceConfig.dir || "");
    if (sourceConfig.type === "projects") {
      widgets.push(...resolveProjectWidgets(sourceDir, includeNames, names));
      continue;
    }
    if (!fs.existsSync(sourceDir) || !fs.statSync(sourceDir).isDirectory()) {
      continue;
    }

    const includes = sourceConfig.include || ["*.vue"];
    const excludes = sourceConfig.exclude || [];
    const files = walkVueFiles(sourceDir, sourceConfig.recursive === true);

    for (const file of files) {
      const relativeFile = normalizePath(path.relative(sourceDir, file));
      if (!matchesAny(relativeFile, includes)) continue;
      if (excludes.length && matchesAny(relativeFile, excludes)) continue;

      const baseName = path.basename(file, ".vue");
      const name = `${sourceConfig.namePrefix || ""}${baseName}`;
      const meta = lookup(name);
      if (
        includeNames.size &&
        !includeNames.has(name) &&
        !includeNames.has(baseName) &&
        !includeNames.has(meta.id) &&
        !includeNames.has(meta.name)
      ) {
        continue;
      }
      if (names.has(name)) {
        throw new Error(`发现重复 Widget 名称：${name}。请通过 namePrefix 消除冲突。`);
      }
      names.add(name);
      widgets.push({
        name,
        file,
        relativeFile,
        sourceDir,
        runtime: "vue3",
        tag: `kb-${toKebab(name)}`,
        version: "v1.0.0",
        description: name,
        iconFile: resolveSiblingIcon(file),
      });
    }
  }

  widgets.forEach(decorateWidget);
  widgets.sort((left, right) => left.packName.localeCompare(right.packName));
  if (!widgets.length) {
    throw new Error("没有找到符合当前配置的 Widget。");
  }
  return widgets;
}

function resolveSiblingIcon(file) {
  const dir = path.dirname(file);
  const base = path.basename(file, path.extname(file));
  const candidates = ["icon.png", `${base}.png`];
  for (const name of candidates) {
    const full = path.join(dir, name);
    if (fs.existsSync(full)) return full;
  }
  return null;
}

function assertSafeOutputDir(outputDir) {
  const relative = path.relative(projectRoot, outputDir);
  if (!relative || relative.startsWith("..") || path.isAbsolute(relative)) {
    throw new Error(`输出目录必须位于当前项目内，且不能是项目根目录：${outputDir}`);
  }
}

// Only the built-in components have a matching entry in runtime-controls.js.
function shareControls(widget) {
  const controls = {
    "packages/core/B_DateTimePicker.vue": ["date-picker"],
    "packages/core/B_Table.vue": ["table", "loading"],
  }[normalizePath(path.relative(projectRoot, widget.file))];
  if (!controls || widget.runtime !== "vue3") return;
  const name = "el-" + controls[0];
  widget.libraries = [...(widget.libraries || []), name];
  widget.uiExternals = {};
  for (const component of controls) {
    const base = "element-plus/es/components/" + component;
    widget.uiExternals[base + "/index.mjs"] = ["PanelionControls", name];
    widget.uiExternals[base + "/style/css.mjs"] = ["PanelionControls", name];
  }
}

function compileWidget(widget, options) {
  const webpackConfig = createWidgetWebpackConfig({
    projectRoot,
    componentFile: widget.file,
    uiExternals: widget.uiExternals,
    outputDir: options.outputDir,
    name: widget.packName || widget.name,
    tag: widget.tag || `kb-${toKebab(widget.packName || widget.name)}`,
    runtime: assertRuntime(widget.runtime, widget.packName || widget.name),
    minify: options.minify,
    sourceMap: options.sourceMap,
  });

  return new Promise((resolve, reject) => {
    const compiler = webpack(webpackConfig);
    compiler.run((error, stats) => {
      const done = (fn) => fn();
      if (error) {
        done(() => reject(error));
        return;
      }
      const info = stats.toJson({ all: false, errors: true, warnings: true });
      if (stats.hasErrors()) {
        done(() =>
          reject(
            new Error(
              info.errors
                .map((item) => (typeof item === "string" ? item : item.message || JSON.stringify(item)))
                .join("\n")
            )
          )
        );
        return;
      }
      if (info.warnings.length) {
        process.stdout.write(
          info.warnings
            .map((warning) => `[${widget.name}] ${typeof warning === "string" ? warning : warning.message || warning}\n`)
            .join("")
        );
      }
      done(() => resolve());
    });
  });
}

function compileOnce(webpackConfig) {
  return new Promise((resolve, reject) => {
    const compiler = webpack(webpackConfig);
    compiler.run((error, stats) => {
      if (error) {
        reject(error);
        return;
      }
      const info = stats.toJson({ all: false, errors: true, warnings: true });
      if (stats.hasErrors()) {
        reject(
          new Error(
            info.errors
              .map((item) => (typeof item === "string" ? item : item.message || JSON.stringify(item)))
              .join("\n")
          )
        );
        return;
      }
      resolve();
    });
  });
}

async function buildSharedRuntimes(outputDir, minify, sharedUi) {
  const runtimeDir = path.join(outputDir, "runtime");
  fs.mkdirSync(runtimeDir, { recursive: true });
  for (const runtime of ["vue3", "react"]) {
    await compileOnce(
      createRuntimeWebpackConfig({
        runtime,
        outputDir: runtimeDir,
        sharedUi,
        minify,
      })
    );
  }
  // Optional runtime and its hashed chunks must be deployed together.
  if (sharedUi) {
    process.stdout.write(`请先将 ${runtimeDir} 整体部署到 Viewer 的 widget-runtime/ 目录。\n`);
    return;
  }
  const hosts = [
    path.resolve(projectRoot, "../maps-flexible-kanban-viewer/public/widget-runtime"),
    path.resolve(projectRoot, "../maps-flexible-kanban-creator/public/widget-runtime"),
    path.resolve(projectRoot, "static/widget-runtime"),
  ];
  for (const dest of hosts) {
    fs.mkdirSync(dest, { recursive: true });
    for (const runtime of ["vue3", "react"]) {
      fs.copyFileSync(path.join(runtimeDir, `${runtime}.js`), path.join(dest, `${runtime}.js`));
    }
  }
  process.stdout.write(`runtime：${runtimeDir}（并已拷到 Viewer/Creator/widgets 静态目录）\n`);
}

function resolveIconFile(sourceDir, folder, iconRel) {
  const rel = typeof iconRel === "string" && iconRel.trim() ? iconRel.trim() : "icon.png";
  const root = path.resolve(sourceDir, folder);
  const full = path.resolve(root, rel);
  if (!full.startsWith(root + path.sep) && full !== root) {
    throw new Error(`${folder} icon 路径非法`);
  }
  return fs.existsSync(full) ? full : null;
}

function iconDataUri(file) {
  const ext = path.extname(file).slice(1).toLowerCase();
  const mime =
    ext === "jpg" || ext === "jpeg" ? "image/jpeg" : ext === "gif" ? "image/gif" : "image/png";
  return `data:${mime};base64,${fs.readFileSync(file).toString("base64")}`;
}

function iconOutName(widget) {
  if (!widget.iconFile) return "";
  const ext = path.extname(widget.iconFile) || ".png";
  return `${widget.packName || widget.name}${ext}`;
}

function ensureWidgetIcon(widget, outputDir) {
  if (widget.iconFile && fs.existsSync(widget.iconFile)) return;
  const generated = path.join(outputDir, `${widget.packName || widget.name}.png`);
  writeGlyphIcon(generated, widget.tone, widget.glyph);
  widget.iconFile = generated;
}

function wrapPrelude(file, widget) {
  const inner = fs.readFileSync(file, "utf8").trim().replace(/;$/, "");
  const meta = {
    format: "custom-element",
    runtime: widget.runtime,
    libraries: widget.libraries,
    tag: widget.tag,
    name: widget.name,
    version: widget.version || "v1.0.0",
    description: widget.description || widget.name,
    emits: widget.emits || [],
    listens: widget.listens || [],
    properties: widget.properties || [],
  };
  if (widget.iconFile) {
    meta.icon = iconDataUri(widget.iconFile);
  }
  // Custom element names are permanent in this document. Preserve the old tag for legacy hosts.
  const digest = crypto.createHash("sha256").update(inner).update(meta.version).digest("hex");
  meta.revisionTag = widget.tag + "-r" + digest.slice(0, 16);
  const head = JSON.stringify(meta);
  fs.writeFileSync(file, `${head.slice(0, -1)},install:function(alias){var api=${inner};api.register(alias||api.tag);return api}}`, "utf8");
}

function installValidateGlobals(dom, runtime) {
  if (runtime === "vue3") {
    dom.window.Vue3 = require(path.join(packModules, "vue/dist/vue.cjs.js"));
  } else if (runtime === "react") {
    dom.window.React = require(path.join(packModules, "react"));
    dom.window.ReactDOM = require(path.join(packModules, "react-dom/client"));
  }
  dom.window.Axios = {
    create() {
      return this;
    },
    get() {
      return Promise.resolve({ data: {} });
    },
    interceptors: { request: { use() {} }, response: { use() {} } },
  };
}

function validateBundle(file, expectedName, runtime) {
  const dom = new JSDOM("<!doctype html><html><head></head><body></body></html>", {
    url: "http://localhost/",
    pretendToBeVisual: true,
  });
  const previous = {
    window: global.window,
    document: global.document,
    navigator: global.navigator,
    self: global.self,
    localStorage: global.localStorage,
    sessionStorage: global.sessionStorage,
    customElements: global.customElements,
    HTMLElement: global.HTMLElement,
  };

  installValidateGlobals(dom, runtime);
  global.window = dom.window;
  global.document = dom.window.document;
  global.navigator = dom.window.navigator;
  global.self = dom.window;
  global.localStorage = dom.window.localStorage;
  global.sessionStorage = dom.window.sessionStorage;
  global.customElements = dom.window.customElements;
  global.HTMLElement = dom.window.HTMLElement;

  try {
    const source = fs.readFileSync(file, "utf8");
    const exported = new Function(`return ${source}`)();
    if (!exported || typeof exported !== "object") {
      throw new Error("执行结果不是对象");
    }
    if (exported.format !== "custom-element" || !exported.tag) {
      throw new Error("产物必须是 Custom Element（format=custom-element + tag）");
    }
    assertRuntime(exported.runtime, expectedName);
    if (exported.runtime !== runtime) throw new Error("元件运行时与构建声明不符");
    if (exported.name !== expectedName) {
      throw new Error(`组件 name 为 ${exported.name}，预期为 ${expectedName}`);
    }
    if (exported.tag.indexOf("-") < 0) {
      throw new Error(`Custom Element 标签非法：${exported.tag}`);
    }
    if (typeof exported.install === "function") {
      for (const name of exported.libraries || []) {
        if (name === "el-date-picker" || name === "el-table") {
          dom.window.PanelionControls = { [name]: require(path.join(packModules, "element-plus")) };
        }
      }
      exported.install();
      exported.install(exported.revisionTag);
      if (!dom.window.customElements.get(exported.revisionTag)) {
        throw new Error("元件版本注册失败");
      }
    }
    if (dom.window.customElements && !dom.window.customElements.get(exported.tag)) {
      throw new Error(`未注册 Custom Element：${exported.tag}`);
    }
    return exported.name;
  } finally {
    dom.window.close();
    Object.keys(previous).forEach((key) => {
      if (previous[key] === undefined) delete global[key];
      else global[key] = previous[key];
    });
  }
}

function replaceLast(source, needle, replacement) {
  const at = source.lastIndexOf(needle);
  if (at < 0) return null;
  return source.slice(0, at) + replacement + source.slice(at + needle.length);
}

function normalizeBundle(file) {
  const source = fs.readFileSync(file, "utf8");
  const assignPrefix = /^\s*(?:var\s+)?__WIDGET__\s*=\s*/;
  const commonJsPrefix = /^\s*module\.exports\s*=\s*/;
  if (assignPrefix.test(source)) {
    fs.writeFileSync(file, source.replace(assignPrefix, ""), "utf8");
    return;
  }
  if (commonJsPrefix.test(source)) {
    fs.writeFileSync(file, source.replace(commonJsPrefix, ""), "utf8");
    return;
  }
  const fromAssign = replaceLast(source, "__WIDGET__ = __webpack_exports__;", "return __webpack_exports__;");
  if (fromAssign) {
    fs.writeFileSync(file, fromAssign, "utf8");
    return;
  }
  const fromAssignMin = replaceLast(source, "__WIDGET__=", "return ");
  if (fromAssignMin) {
    fs.writeFileSync(file, fromAssignMin, "utf8");
    return;
  }
  const fromCjs = replaceLast(source, "module.exports = __webpack_exports__;", "return __webpack_exports__;");
  if (fromCjs) {
    fs.writeFileSync(file, fromCjs, "utf8");
    return;
  }
  throw new Error(`产物缺少预期的导出外壳：${file}`);
}

function createManifest(widgets, config, outputDir) {
  const runtimes = {};
  if (widgets.some((widget) => widget.runtime === "vue3")) runtimes.vue3 = "runtime/vue3.js";
  if (widgets.some((widget) => widget.runtime === "react")) runtimes.react = "runtime/react.js";
  return {
    generatedAt: new Date().toISOString(),
    format: "flexible-kanban-custom-element-v1",
    host: "kanban-host-v1",
    runtimes,
    outputDir: normalizePath(path.relative(projectRoot, outputDir)),
    widgets: widgets.map((widget) => {
      const fileName = `${widget.packName || widget.name}.js`;
      const outputFile = path.join(outputDir, fileName);
      const content = fs.readFileSync(outputFile);
      const metadata = (config.metadata && config.metadata[widget.name]) || {};
      return {
        name: widget.name,
        runtime: widget.runtime,
        libraries: widget.libraries,
        tag: widget.tag || `kb-${toKebab(widget.name)}`,
        version: widget.version || metadata.version || "v1.0.0",
        description: widget.description || metadata.description || widget.name,
        group: widget.group || undefined,
        emits: widget.emits || [],
        listens: widget.listens || [],
        properties: widget.properties || [],
        file: fileName,
        icon: iconOutName(widget) || undefined,
        source: normalizePath(path.relative(projectRoot, widget.file)),
        size: content.length,
        sha256: crypto.createHash("sha256").update(content).digest("hex"),
      };
    }),
  };
}

async function main() {
  if (!fs.existsSync(path.join(packModules, "webpack"))) {
    throw new Error("先在 maps-flexible-kanban-widgets/build/pack 执行 npm install --registry=https://registry.npmmirror.com");
  }
  const args = parseArgs(process.argv.slice(2));
  // 边界检查不过关不出包（--skip-boundary 只给本地排障用）
  if (!args["skip-boundary"]) {
    execFileSync(process.execPath, [path.join(__dirname, "check-boundary.js")], { stdio: "inherit" });
  }
  const configPath = path.resolve(
    projectRoot,
    typeof args.config === "string" ? args.config : "widget-build.config.js"
  );
  if (!fs.existsSync(configPath)) {
    throw new Error(`打包配置不存在：${configPath}`);
  }
  delete require.cache[require.resolve(configPath)];
  const config = require(configPath);
  const includeNames = new Set(
    typeof args.include === "string"
      ? args.include.split(",").map((item) => item.trim()).filter(Boolean)
      : []
  );
  const outputDir = path.resolve(
    projectRoot,
    typeof args.output === "string" ? args.output : config.outputDir || "dist/import"
  );
  assertSafeOutputDir(outputDir);

  const options = {
    outputDir,
    minify: args["no-minify"] ? false : config.minify !== false,
    sourceMap: config.sourceMap === true,
  };
  const widgets = resolveWidgets(config, includeNames);
  const sharedUi = args["shared-ui"] === true;
  if (sharedUi) widgets.forEach(shareControls);
  if (config.clean !== false && !args["no-clean"]) {
    rimraf.sync(outputDir);
    rimraf.sync(`${outputDir}.zip`);
  }
  fs.mkdirSync(outputDir, { recursive: true });
  if (widgets.some((widget) => widget.runtime === "vue3" || widget.runtime === "react")) {
    await buildSharedRuntimes(outputDir, options.minify, sharedUi);
  }

  process.stdout.write(`准备打包 ${widgets.length} 个 Widget 到 ${outputDir}\n`);
  for (const widget of widgets) {
    process.stdout.write(`  -> ${widget.packName} / ${widget.name} (${widget.runtime})\n`);
    ensureWidgetIcon(widget, outputDir);
    await compileWidget(widget, options);
    const outFile = path.join(outputDir, `${widget.packName || widget.name}.js`);
    normalizeBundle(outFile);
    wrapPrelude(outFile, widget);
    if (widget.iconFile) {
      const iconDest = path.join(outputDir, iconOutName(widget));
      if (path.resolve(widget.iconFile) !== path.resolve(iconDest)) {
        fs.copyFileSync(widget.iconFile, iconDest);
      }
    }
    if (config.validate !== false) {
      validateBundle(outFile, widget.name, widget.runtime);
    }
  }

  if (config.manifest !== false) {
    const manifest = createManifest(widgets, config, outputDir);
    fs.writeFileSync(
      path.join(outputDir, "manifest.json"),
      `${JSON.stringify(manifest, null, 2)}\n`,
      "utf8"
    );
  }

  if (args.zip) {
    const zipPath = path.resolve(
      projectRoot,
      typeof args.zip === "string" ? args.zip : `${outputDir}.zip`
    );
    const zipRel = path.relative(projectRoot, zipPath);
    if (!zipRel || zipRel.startsWith("..") || path.isAbsolute(zipRel)) {
      throw new Error(`zip 必须写在项目内：${zipPath}`);
    }
    const zipFiles = [];
    const walkZip = (dir, prefix) => {
      for (const name of fs.readdirSync(dir)) {
        const full = path.join(dir, name);
        const rel = prefix ? `${prefix}/${name}` : name;
        if (fs.statSync(full).isDirectory()) walkZip(full, rel);
        else if (name.endsWith(".js") || name === "manifest.json" || /\.(png|jpe?g|gif)$/i.test(name)) {
          zipFiles.push({ name: rel, data: fs.readFileSync(full) });
        }
      }
    };
    walkZip(outputDir, "");
    writeZip(zipPath, zipFiles);
    process.stdout.write(`zip：${zipPath}\n`);
  }

  process.stdout.write(
    `完成：${widgets.length} 个 Widget 已生成。元件管理可上传单个 .js 或整个 zip。\n`
  );
  process.exit(0);
}

main().catch((error) => {
  process.stderr.write(`Widget 打包失败：${error.stack || error.message || error}\n`);
  process.exit(1);
});
