"""Build actual packs, then exercise the Viewer adapter with all runtimes on one page."""

from pathlib import Path
import json
import shutil
import subprocess
import tempfile

from playwright.sync_api import expect, sync_playwright

ROOT = Path(__file__).resolve().parents[1]
VIEWER = ROOT / "maps-flexible-kanban-viewer"
WIDGETS = ROOT / "maps-flexible-kanban-widgets"
RUNTIMES = ("vue2", "vue3", "react")

VUE = """<template><button @click="$emit('commit', label)">{{ label }}</button></template>
<script>
export default {
    props: ['label'],
    emits: ['commit'],
    mounted() { window.mounts++; },
    CLEANUP() { window.disposals++; }
}
</script>
"""
REACT = """import { useEffect } from 'react';
export default function Probe({ label, onCommit }) {
    useEffect(() => { window.mounts++; return () => { window.disposals++; }; }, []);
    return <button disabled={!onCommit} onClick={() => onCommit(label)}>{label}</button>;
}
"""


LEGACY = """{
    format: "custom-element", runtime: "vue2", tag: "probe-vue2",
    install() {
        customElements.define(this.tag, class extends HTMLElement {
            connectedCallback() {
                this._vm = new window.vue({
                    render: h => h("button", {
                        on: {click: () => this.widgetListeners.commit?.(this.widgetProps.label)}
                    }, this.widgetProps.label)
                });
                this.appendChild(this._vm.$mount().$el);
                window.mounts++;
            }
            disconnectedCallback() {
                this._vm.$destroy();
                this.replaceChildren();
                window.disposals++;
            }
        });
    }
}"""


def check_compiler():
    # Test the effective CLI rule, including the loader selected by the CLI.
    subprocess.run(
        [
            "node",
            "-e",
            """
            const assert = require('node:assert/strict');
            const Service = require('@vue/cli-service');
            const service = new Service(process.cwd());
            service.init('production');
            const vue = service.resolveChainableWebpackConfig().module.rule('vue');
            assert.equal(vue.use('vue-loader').get('loader'), require.resolve('vue-loader'));
            assert.match(require('vue-loader/package.json').version, /^17[.]/);
            assert.match(require('@vue/compiler-sfc').version, /^3[.]/);
            assert.throws(() => require.resolve('vue-template-compiler'), {code:'MODULE_NOT_FOUND'});
            """,
        ],
        cwd=VIEWER,
        check=True,
    )


def build(root):
    # The packer also writes sibling runtime assets. Keep all output in this temporary tree.
    project = root / "widgets"
    shutil.copytree(
        WIDGETS / "build",
        project / "build",
        ignore=shutil.ignore_patterns("node_modules"),
    )
    tools = WIDGETS / "build/pack/node_modules"
    (project / "build/pack/node_modules").symlink_to(tools, target_is_directory=True)
    lock = json.loads((WIDGETS / "build/pack/package-lock.json").read_text())[
        "packages"
    ]
    for path, package in lock.items():
        assert not path.endswith("/vue-template-compiler")
        if path.endswith(("/vue", "/@vue/compiler-sfc")):
            assert package["version"].startswith("3.")
        if path.endswith("/vue-loader"):
            assert package["version"].startswith("17.")
    (project / "widget-build.config.js").write_text(
        'module.exports={sources:[{type:"projects",dir:"packages/widgets"}]};'
    )
    probes = [
        ("Probe" + runtime.capitalize(), runtime)
        for runtime in RUNTIMES
        if runtime != "vue2"
    ]
    for name, runtime in [*probes, ("ProbeLibraries", "vue3")]:
        args = [] if name == "ProbeVue3" else ["--runtime=" + runtime]
        subprocess.run(
            ["node", "build/cli/create-widget.js", name, *args],
            cwd=project,
            check=True,
        )
        base = project / "packages/widgets" / name
        meta = json.loads((base / "widget.json").read_text())
        assert meta["runtime"] == runtime
        if name == "ProbeLibraries":
            meta["libraries"] = ["echarts", "x6"]
            (base / "widget.json").write_text(json.dumps(meta))
        source = (
            REACT if runtime == "react" else VUE.replace("CLEANUP", "beforeUnmount")
        )
        (base / meta["entry"]).write_text(source)
    # A legacy source declaration must fail before output cleanup.
    manifest = project / "packages/widgets/ProbeLibraries/widget.json"
    meta = json.loads(manifest.read_text())
    manifest.write_text(json.dumps({**meta, "runtime": "vue2"}))
    dist = project / "dist/import"
    dist.mkdir(parents=True)
    marker = dist / "previous.js"
    marker.write_text("keep")
    command = ["node", "build/pack/build-widgets.js"]
    failed = subprocess.run(command, cwd=project, capture_output=True, encoding="utf-8")
    assert failed.returncode and "Vue 2 源码" in failed.stderr, failed.stderr
    assert marker.read_text() == "keep"

    manifest.write_text(json.dumps(meta))
    subprocess.run(command, cwd=project, check=True)
    assert not marker.exists()
    widgets = json.loads((dist / "manifest.json").read_text())["widgets"]
    probe = next(w for w in widgets if w["file"] == "ProbeLibraries.js")
    assert probe["libraries"] == ["echarts", "x6"]
    assert '"libraries":["echarts","x6"]' in (dist / probe["file"]).read_text()
    assert all("libraries" not in w for w in widgets if w != probe)
    # Keep the published Vue 2 adapter contract under test without a template compiler.
    (dist / "ProbeVue2.js").write_text(LEGACY)
    return dist


def exercise(page, dist):
    assets = {
        "/loader.js": VIEWER / "src/util/loadWidget.js",
        "/widgetLegacyApi.js": VIEWER / "src/util/widgetLegacyApi.js",
        "/widgetLibraries.js": VIEWER / "src/util/widgetLibraries.js",
        "/shell.js": VIEWER / "node_modules/@vue/compat/dist/vue.global.prod.js",
        **{
            f"/widget-runtime/{name}.js": VIEWER / f"public/widget-runtime/{name}.js"
            for name in RUNTIMES
        },
        **{f"/{name}": dist / f"Probe{name.capitalize()}.js" for name in RUNTIMES},
    }
    requested = []
    errors = []
    page.on("pageerror", lambda error: errors.append(str(error)))

    def serve(route):
        path = route.request.url.removeprefix("http://localhost")
        if path == "/":
            return route.fulfill(content_type="text/html", body='<div id="app"></div>')
        requested.append(path)
        route.fulfill(content_type="text/javascript", path=assets[path])

    page.route("**/*", serve)
    page.goto("http://localhost/")
    page.add_script_tag(url="/shell.js")
    page.evaluate(
        """async runtimes => {
        window.legacyBus = new Vue();
        window.mounts = window.disposals = 0;
        window.events = [];
        const { loadWidget } = await import('/loader.js');
        const fetchPack = async path => ({code:0, result:await (await fetch(path)).text()});
        const widgets = await Promise.all(runtimes.map(name => loadWidget('/'+name,fetchPack)));
        window.host = new Vue({
            data: {label:'first', enabled:true, listening:true},
            render(h) {
                return h('main',this.enabled ? widgets.map((component,i) =>
                    h(component, {key:i,attrs:{label:this.label},
                        on:this.listening ? {commit: value=>events.push([runtimes[i],value])} : {}})) : []);
            }
        }).$mount('#app');
    }""",
        list(RUNTIMES),
    )
    page.wait_for_function("mounts === 3")
    assert page.evaluate(
        "typeof Vue.configureCompat === 'function' && Vue !== window.vue"
    )
    assert page.evaluate("window.vue.version.startsWith('2.') && !window.vue.compile")
    buttons = page.locator("button")
    assert buttons.all_text_contents() == ["first"] * 3
    page.evaluate("host.label = 'second'")
    expect(buttons).to_have_text(["second"] * 3)
    for button in buttons.all():
        button.click()
    assert page.evaluate("events") == [[r, "second"] for r in RUNTIMES]
    page.evaluate("host.listening=false")
    expect(buttons.last).to_be_disabled()
    for button in buttons.all()[:2]:
        button.click()
    assert page.evaluate("events.length") == 3
    page.evaluate("host.listening=true")
    expect(buttons.last).to_be_enabled()
    for button in buttons.all():
        button.click()
    assert page.evaluate("events") == [[r, "second"] for r in RUNTIMES] * 2
    assert page.evaluate("mounts") == 3
    page.evaluate("host.enabled=false")
    page.wait_for_function("disposals === 3")
    assert buttons.count() == 0
    page.evaluate("host.enabled=true")
    page.wait_for_function("mounts === 6")
    assert buttons.all_text_contents() == ["second"] * 3
    for name in RUNTIMES:
        assert requested.count(f"/widget-runtime/{name}.js") == 1, requested
    assert not errors, errors


if __name__ == "__main__":
    check_compiler()
    with tempfile.TemporaryDirectory() as directory:
        dist = build(Path(directory))
        with sync_playwright() as playwright:
            browser = playwright.chromium.launch()
            try:
                exercise(browser.new_page(), dist)
            finally:
                browser.close()
    print("PASS: Vue 2, Vue 3 and React packs share a Viewer, update, emit and remount")
