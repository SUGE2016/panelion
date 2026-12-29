"""Exercise unmodified packages with the real Viewer host, loader and runtime bundles."""

from pathlib import Path
import hashlib
import gzip
import json
import sys
from playwright.sync_api import expect, sync_playwright


def exercise_controls(page, packs):
    page.evaluate(
        """async packs => {
            document.documentElement.style.fontSize = '192px';
            document.body.style.fontSize = '16px';
            Object.assign(probe.properties, {
                card:{config:{showHeader:true, title:'Status', buttonLabel:'Details',
                    options:[{id:1,type:'info',key:'status',content:'Pending'}]}},
                table:{config:{isSelection:true,showHeader:true,isRefresh:true}},
                date:{config:{type:'daterange',width:360,clearable:true}},
                toggle:{config:{activeValue:'ON',inactiveValue:'OFF'}},
                full:{config:{isFull:true,activeValue:'true',inactiveValue:'false'}}
            });
            window.calls = [];
            window.handlers = {};
            for (const key of ['card_click','table_init','table_rowClick','table_selection',
                               'date_change','toggle_change','fullScreen','exitScreen']) {
                handlers[key] = value => calls.push([key, JSON.stringify(value)]);
                probe.emitter.on(key, handlers[key]);
            }
            await probe.mount('card',packs.B_Card);
            await probe.mount('table',packs.B_Table);
            await probe.mount('other',packs.B_Table,{},'other-page');
            await probe.mount('date',packs.B_DateTimePicker);
            await probe.mount('toggle',packs.B_Switch);
            await probe.mount('full',packs.B_Switch);
            probe.emitter.emit('card_data',{status:'Ready'});
            probe.emitter.emit('table_init',{tableColumn:[{label:'Name',prop:'name'}],
                tableData:[{name:'Alpha'},{name:'Beta'}]});
            await Vue3.nextTick();
        }""",
        packs,
    )
    assert page.evaluate(
        """() => {
            const range = probe.host.getValue('date'), query = probe.host.getValue('table');
            return range.length === 2 && range.every(Number.isInteger) &&
                range[1] > range[0] && query.start_time.length === 14 &&
                query.end_time > query.start_time && !probe.host.getValue('other');
        }"""
    )
    expect(page.locator(".info-item")).to_contain_text("Ready")
    page.get_by_role("button", name="Details").click()
    assert page.evaluate("calls.some(([key])=>key==='card_click')")
    page.get_by_text("Alpha", exact=True).first.click()
    assert page.evaluate(
        "calls.some(([k,v])=>k==='table_rowClick' && JSON.parse(v).name==='Alpha')"
    )
    page.locator(".el-table__body .el-checkbox").first.click()
    assert page.evaluate("probe.host.getValue('table')[0].name") == "Alpha"
    for value in ("ON", "OFF"):
        page.locator(".el-switch").first.click()
        assert page.evaluate("probe.host.getValue('toggle')") == value
        page.locator(".el-switch").last.click()
    assert page.evaluate("calls.map(([k])=>k).filter(k=>k.endsWith('Screen'))") == [
        "fullScreen",
        "exitScreen",
    ]
    page.locator(".el-date-editor").hover()
    page.locator(".el-range__close-icon").click()
    assert page.evaluate("probe.host.getValue('date') === null")
    assert page.evaluate(
        "!probe.host.getValue('other') && !('start_time' in probe.host.getValue('table'))"
    )
    page.locator(".el-range-input").first.click()
    days = page.locator(".el-date-table td.available:not(.prev-month):not(.next-month)")
    days.nth(2).click()
    days.nth(6).click()
    page.wait_for_function("probe.host.getValue('date')?.length === 2", timeout=3000)
    assert page.evaluate("""() => {
        const [start,end] = probe.host.getValue('date');
        const query = probe.host.getValue('table');
        return Number.isInteger(start) && Number.isInteger(end) && start < end &&
            query.start_time.length === 14 && query.start_time < query.end_time &&
            !probe.host.getValue('other');
    }""")
    page.evaluate("""() => {
        probe.clear();
        for (const [key, fn] of Object.entries(handlers)) probe.emitter.off(key, fn);
    }""")
    assert page.evaluate(
        "!probe.emitter.eventNames().length && !Object.keys(probe.host.getValues()).length"
    )
    print(
        "PASS card, table selection, date range, page isolation, switch and fullscreen"
    )


here = Path(__file__).resolve().parent
out = here / "out"
viewer = here.parent
archive = Path(sys.argv[1]) if len(sys.argv) > 1 else viewer.parent / "legacy"


def read_packs(folder):
    manifest = json.loads((folder / "manifest.json").read_text())
    result = {}
    for row in manifest["widgets"]:
        data = (folder / row["file"]).read_bytes()
        assert hashlib.sha256(data).hexdigest() == row["sha256"], row["file"]
        result[Path(row["file"]).stem] = data.decode()
    assert len(result) == 11
    return result, {row["runtime"] for row in manifest["widgets"]}


packs, runtimes = read_packs(archive)
print("Verified 11 original SHA-256 digests")
modern = runtimes == {"vue3"}
runtime_dir = archive / "runtime"
shared_ui = any(runtime_dir.glob("controls-common.*.js"))
profile = sys.argv[2] if len(sys.argv) > 2 else "lean"
assert profile in ["core", "lean", "vue2"]
if profile == "core":
    packs = {k: v for k, v in packs.items() if not k.startswith("B_")}
    assert len(packs) == 6
for f in [
    out / "lean.js",
    out / "host.js",
    viewer / "legacy-runtime/node_modules/vue/dist/vue.runtime.min.js",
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
                viewer / "legacy-runtime/node_modules/vue/dist/vue.runtime.min.js"
            ).read_text() + "\n;window.vue=window.Vue;"
            return route.fulfill(body=code, content_type="text/javascript")
        if name in ["host.js", "vue2.js"]:
            f = out / (profile + ".js" if name == "vue2.js" else name)
        elif shared_ui and (name == "vue3.js" or name.startswith("controls-")):
            if name.startswith("controls-date.") and requests.count(name) == 1:
                return route.abort()
            f = runtime_dir / name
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
    if not modern:
        assert page.evaluate(
            """async src=>{try{await probe.mount('fail',src);return false}catch(e){return !window.vue && !document.querySelector('[data-runtime=vue2]')}}""",
            packs["Button"],
        )
        print("Network failure cleaned up")

    if shared_ui:

        def downloads():
            return [n.split(".")[0] for n in requests if n.startswith("controls-")]

        assert not downloads()
        page.evaluate("src => probe.mount('table', src)", packs["B_Table"])
        assert sorted(downloads()) == ["controls-common", "controls-table"]
        page.evaluate("probe.clear()")
        assert page.evaluate(
            """async src => {try { await probe.mount('date', src); return false }
              catch (e) { return e.name === 'ChunkLoadError' }}""",
            packs["B_DateTimePicker"],
        )

    def mount():
        page.evaluate(
            """async packs=>{
            const props={Button:{text:'Run'},Text:{text:'Ready',listenEvent:'display'},Select:{options:['a','b']},Image:{src:'data:image/gif;base64,R0lGODlhAQABAAD/ACwAAAAAAQABAAACADs='}};
            await Promise.all(Object.entries(packs).map(([k,s])=>probe.mount(k,s,props[k])));
            await Vue3.nextTick();
            await window.vue?.nextTick();
        }""",
            packs,
        )
        state = page.evaluate(
            """()=>Object.fromEntries(Array.from(probe.active,([k,{el}])=>[k,[!!(el._vm || el._instance),el.firstElementChild?.className||'',el.querySelectorAll('*').length]]))"""
        )
        print("Mounted:", state)
        assert all(v[0] and v[2] for v in state.values()), errors
        assert not errors, errors

    mount()
    print(
        "Widget runtime",
        page.evaluate("widgetHost.Vue?.version || Vue3.version"),
        requests,
    )
    assert requests.count("vue2.js") == (0 if modern else 2)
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
    assert page.evaluate(
        "oldNodes.every(el=>!el._vm && !el._instance && el.childNodes.length===0)"
    )
    if modern and profile != "core":
        exercise_controls(page, packs)
        assert not errors, errors
    mount()
    assert requests.count("vue2.js") == (0 if modern else 2)
    assert page.locator("#modern").inner_text().replace("\n", "") == "modernreact"
    assert not errors, errors
    if len(sys.argv) > 3:
        rebuilt, _ = read_packs(Path(sys.argv[3]))
        assert rebuilt.keys() == packs.keys()
        page.evaluate(
            """async packs=>{
                await Promise.all(Object.entries(packs).map(([k,s])=>probe.mount('next-'+k,s)));
                await window.vue?.nextTick();
            }""",
            rebuilt,
        )
        assert page.evaluate("""() => probe.active.size === 22 &&
            [...probe.active.values()].every(({el}) => (el._vm || el._instance) && el.firstElementChild)""")
        changed = [key for key in packs if rebuilt[key] != packs[key]]
        assert page.evaluate(
            """keys => keys.every(k => probe.active.get(k).el.localName !==
                probe.active.get('next-' + k).el.localName)""",
            changed,
        )
        assert page.locator("main .el-table").count() == 2
        for i, value in enumerate(["old", "new"]):
            field = page.locator("main .kb-widget input[type=text]").nth(i)
            field.fill(value)
            field.press("Enter")
        assert page.evaluate(
            "['TextInput','next-TextInput'].map(id => probe.host.getValue(id))"
        ) == ["old", "new"]
        page.evaluate("probe.clear()")
        assert page.evaluate(
            "probe.emitter.eventNames().length===0 && Object.keys(probe.host.getValues()).length===0"
        )
        assert requests.count("vue2.js") == (0 if modern else 2)
        assert not errors, errors
        print(
            "PASS 11 original + 11 rebuilt widgets, independent inputs and clean unmount"
        )
    if shared_ui:
        assert sorted(downloads()) == [
            "controls-common",
            "controls-date",
            "controls-date",
            "controls-table",
        ]
    print("PASS", profile)
    b.close()
