"""Static test packs exercise both declared and legacy dependencies in a real Viewer."""

from playwright.sync_api import expect

# Use computed access for the declared dependency. The old graph pack has no libraries field.
CHART = """{
  format:"custom-element",runtime:"vue2",tag:"probe-chart",libraries:["echarts"],
  install(){
    if(customElements.get(this.tag)) return;
    const charts=window.widgetHost.Vue.prototype["$"+"echarts"];
    customElements.define(this.tag,class extends HTMLElement {
      connectedCallback(){
        this.chart=charts.init(this,null,{renderer:"svg",width:260,height:140});
        this.chart.setOption({animation:false,xAxis:{type:"category",data:["Ship"]},
          yAxis:{type:"value"},series:[{type:"bar",data:[7]}]});
      }
      disconnectedCallback(){ this.chart.dispose(); }
    })
  }
}"""
GRAPH = """{
  format:"custom-element",runtime:"vue2",tag:"probe-graph",
  install(){
    if(customElements.get(this.tag)) return;
    const Graph=window.X6.Graph;
    customElements.define(this.tag,class extends HTMLElement{
      connectedCallback(){
        this.graph=new Graph({container:this,width:260,height:140});
        this.graph.addNode({shape:"rect",width:120,height:50,label:"Load"});
        this.graph.addNode({shape:"vue-shape",x:130,width:110,height:50,
          component:{template:"<span class='shape-label'>Ready</span>"}});
      }
      disconnectedCallback(){this.graph.dispose();}
    })
  }
}"""


def verify_libraries(page, base, pages, loaded, native):
    assert not loaded, loaded
    print("PASS dashboard and 11 legacy widgets: no chart libraries")
    first, second = ("chart", "graph") if native else ("graph", "chart")
    names = {"chart": "echarts", "graph": "x6"}

    def show(kind):
        page.goto(base + "#/app/" + pages[kind])
        target = page.locator(f"probe-{kind} svg")
        expect(target.first).to_be_attached(timeout=15000)
        if kind == "chart":
            expect(
                page.locator("probe-chart svg text").filter(has_text="Ship").first
            ).to_be_attached()
            assert page.evaluate("window.echarts===widgetHost.Vue.prototype.$echarts")
        else:
            expect(page.locator("probe-graph .x6-node").first).to_be_attached()
            expect(page.locator("probe-graph .shape-label").first).to_have_text("Ready")
            assert page.evaluate("typeof X6.Graph.registerVueComponent === 'function'")

    show(first)
    assert loaded == [names[first]], loaded
    print("PASS first render", first, loaded)
    failed = names[second]
    page.route(f"**/js/widget-{failed}.*.js", lambda r: r.abort(), times=1)
    page.goto(base + "#/app/" + pages[second])
    expect(page.locator(".el-message--error").first).to_be_visible(timeout=10000)
    assert not page.evaluate("!!window." + ("X6" if native else "echarts"))
    show(first)
    assert loaded == [names[first], failed], loaded
    print("PASS failed download leaves the other library usable", failed)
    show(second)
    expected = [names[first], failed, failed]
    assert loaded == expected, loaded
    show(first)
    assert loaded == expected, loaded
    print("PASS SVG bar chart, X6 node and Vue shape plugin, remount", loaded)
