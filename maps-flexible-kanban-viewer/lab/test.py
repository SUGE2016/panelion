"""Exercise unmodified packages with the real Viewer host, loader and runtime bundles."""

from pathlib import Path
import hashlib
import gzip
import json
import sys
from playwright.sync_api import sync_playwright

here = Path(__file__).resolve().parent
out = here / "out"
viewer = here.parent
archive = Path(sys.argv[1]) if len(sys.argv) > 1 else viewer.parent / "legacy"
manifest = json.loads((archive / "manifest.json").read_text())
packs = {}
for row in manifest["widgets"]:
    data = (archive / row["file"]).read_bytes()
    assert hashlib.sha256(data).hexdigest() == row["sha256"], row["file"]
    packs[Path(row["file"]).stem] = data.decode()
assert len(packs) == 11
print("Verified 11 original SHA-256 digests")
profile = sys.argv[2] if len(sys.argv) > 2 else "lean"
assert profile in ["core", "lean", "vue2"]
if profile == "core":
    packs = {k: v for k, v in packs.items() if not k.startswith("B_")}
    assert len(packs) == 6
for f in [
    out / "lean.js",
    out / "host.js",
    viewer / "node_modules/vue/dist/vue.min.js",
    out / "vue2.js",
]:
    print(f.name, len(f.read_bytes()), len(gzip.compress(f.read_bytes())))
with sync_playwright() as p:
    b = p.chromium.launch()
    page = b.new_page()
    requests = []
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e)[:200]))
    page.on(
        "console",
        lambda m: errors.append(m.text[:170])
        if m.type == "error" and "Failed to load resource" not in m.text
        else None,
    )

    def serve(route):
        url = route.request.url
        if url == "http://localhost/":
            return route.fulfill(
                body='<div id="modern"></div><main></main><script src="/host.js"></script>',
                content_type="text/html",
            )
        name = url.split("/")[-1]
        if name.split("?")[0] == "frame":
            return route.fulfill(content_type="text/html", body="<div>Preview</div>")
        requests.append(name)
        if name == "vue2.js" and requests.count(name) == 1:
            return route.abort()
        if profile == "core" and name == "vue2.js":
            code = (
                viewer / "node_modules/vue/dist/vue.min.js"
            ).read_text() + "\n;window.vue=window.Vue;"
            return route.fulfill(body=code, content_type="text/javascript")
        if name in ["host.js", "vue2.js"]:
            f = out / (profile + ".js" if name == "vue2.js" else name)
        elif name in ["vue3.js", "react.js"]:
            f = viewer / "public/widget-runtime" / name
        else:
            return route.abort()
        return route.fulfill(path=f, content_type="text/javascript")

    page.route("**/*", serve)
    page.goto("http://localhost/")
    page.evaluate("""async () => {
        await Promise.all(['vue3','react'].map(probe.ensureRuntime));
        const h=Vue3.h;
        Vue3.createApp({render:()=>h('div',[h('span','modern'),h('div',{id:'r'})])}).mount('#modern');
        ReactDOM.createRoot(document.querySelector('#r')).render(React.createElement('b',null,'react'));
    }""")
    page.wait_for_selector("#modern b")
    assert "vue2.js" not in requests and not page.evaluate(
        "!!(window.vue||window.Vue||widgetHost.Vue)"
    )
    print("Modern mount, no Vue 2:", requests)
    assert page.evaluate(
        """async src=>{try{await probe.mount('fail',src);return false}catch(e){return !window.vue && !document.querySelector('[data-runtime=vue2]')}}""",
        packs["Button"],
    )
    print("Network failure cleaned up")

    def mount():
        page.evaluate(
            """async packs=>{
            const props={Button:{text:'Run'},Text:{text:'Ready',listenEvent:'display'},Select:{options:['a','b']},Image:{src:'data:image/gif;base64,R0lGODlhAQABAAD/ACwAAAAAAQABAAACADs='}};
            await Promise.all(Object.entries(packs).map(([k,s])=>probe.mount(k,s,props[k])));
            await Vue3.nextTick();
            await window.vue.nextTick();
        }""",
            packs,
        )
        state = page.evaluate(
            """()=>Object.fromEntries(Array.from(probe.active,([k,{el}])=>[k,[!!el._vm,el.firstElementChild?.className||'',el.querySelectorAll('*').length]]))"""
        )
        print("Mounted:", state)
        assert all(v[0] and v[2] for v in state.values()), errors
        assert not errors, errors

    mount()
    print("Vue2 loaded", page.evaluate("widgetHost.Vue.version"), requests)
    assert requests.count("vue2.js") == 2
    page.evaluate(
        """()=>{window.collected=[];for(const [id,name] of [['Button','click'],['TextInput','submit'],['NumberInput','change'],['Select','change'],['B_Switch','change']])probe.host.on({id,name},()=>collected.push(id))}"""
    )
    page.set_default_timeout(3000)
    page.locator("main button").filter(has_text="Run").click()
    if profile != "core":
        page.locator("main .el-switch").click()
    page.locator("main input[type=range]").press("ArrowRight")
    page.locator("main select").select_option(index=1)
    page.locator("main .kb-widget input[type=text]").fill("T-101")
    page.locator("main .kb-widget input[type=text]").press("Enter")
    assert page.evaluate("collected") == ["Button"] + (
        ["B_Switch"] if profile != "core" else []
    ) + ["NumberInput", "Select", "TextInput"]
    assert page.evaluate('probe.host.getValue("TextInput")') == "T-101"
    assert page.evaluate('probe.host.getValue("Select")') == "a"
    if profile != "core":
        assert (
            page.frame_locator("main iframe").locator("div").inner_text() == "Preview"
        )
        assert page.locator("main .el-table").count() == 1
        assert page.locator("main .el-card").count() == 1
        assert page.locator("main .el-date-editor").count() == 1
    print("Collected", page.evaluate("collected"))
    print("State", page.evaluate("probe.host.getValues()"))
    page.evaluate("""()=>probe.emitter.emit("Text_in",{text:'Received'})""")
    page.wait_for_function(
        "document.querySelector('main').textContent.includes('Received')", timeout=3000
    )
    page.evaluate(
        """()=>{for (const name of probe.emitter.eventNames()) if (/_click$|_change$|_submit$/.test(name)) probe.emitter.removeAllListeners(name)}"""
    )
    page.evaluate(
        """()=>{window.oldNodes=Array.from(probe.active.values(),v=>v.el);probe.clear()}"""
    )
    print(
        "After unmount",
        page.evaluate(
            "()=>[probe.emitter.eventNames(),probe.host.getValues(),probe.host.listeners('display')]"
        ),
    )
    assert page.evaluate(
        "probe.emitter.eventNames().length===0 && Object.keys(probe.host.getValues()).length===0 && !probe.host.listeners('display').length"
    )
    assert page.evaluate("oldNodes.every(el=>!el._vm && el.childNodes.length===0)")
    mount()
    assert requests.count("vue2.js") == 2
    assert page.locator("#modern").inner_text().replace("\n", "") == "modernreact"
    assert not errors, errors
    print("PASS", profile)
    b.close()
