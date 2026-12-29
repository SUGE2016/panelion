{
  "format": "custom-element",
  "runtime": "vue2",
  "tag": "hqit-demo-dashboard",
  "name": "通用生产看板",
  install: function () {
    const tag = "hqit-demo-dashboard";
    const orders = [
      { name: "装配 A 线", plan: 480, done: 416, quality: "99.2%" },
      { name: "装配 B 线", plan: 360, done: 302, quality: "98.7%" },
      { name: "检测工位", plan: 240, done: 228, quality: "99.6%" },
    ];
    if (customElements.get(tag)) return;
    customElements.define(tag, class extends HTMLElement {
      constructor() {
        super();
        this.attachShadow({ mode: "open" });
        this.batch = 0;
      }
      connectedCallback() {
        this.render();
        // The full-page demo follows the space left by the Viewer header.
        const stage = this.closest(".stage");
        if (!stage) return;
        this.resize = new ResizeObserver(([entry]) => {
          this.style.height = entry.contentRect.height + "px";
        });
        this.resize.observe(stage);
      }
      disconnectedCallback() { this.resize?.disconnect(); }
      render() {
        const completed = 946 + this.batch * 12;
        this.shadowRoot.innerHTML = `
          <style>
            :host{display:block;font-family:system-ui,sans-serif;color:#e6eefc;background:#101c31;overflow:auto}
            *{box-sizing:border-box}main{padding:28px;max-width:1600px;margin:auto;min-height:100%;display:grid;grid-template-rows:auto auto 1fr auto}
            .panel{display:flex;flex-direction:column}.panel table,[data-lines]{flex:1}
            [data-lines]{display:grid;grid-template-rows:repeat(3,auto 1fr)}
            header{display:flex;justify-content:space-between;align-items:center;gap:20px;margin-bottom:24px}
            h1{font-size:28px;margin:6px 0}p{color:#9fb2ce;margin:6px 0;font-size:14px}
            .eyebrow{color:#57d3bc;font-size:12px;letter-spacing:2px}.metrics{display:grid;grid-template-columns:repeat(4,1fr);gap:16px}
            article,.panel{background:#182943;border:1px solid #2b4162;border-radius:12px;padding:22px}
            article strong{display:block;font-size:34px;margin:12px 0;color:#fff}article span{color:#93aac8;font-size:13px}
            .body{display:grid;grid-template-columns:1.6fr 1fr;gap:16px;margin-top:20px}h2{font-size:18px;margin:0 0 22px}
            table{border-collapse:collapse;width:100%;font-size:14px}th,td{text-align:left;padding:15px 8px;border-bottom:1px solid #2b4162}th{color:#93aac8;font-weight:500}
            .bar{height:9px;background:#263c5b;border-radius:9px;margin:8px 0 20px;overflow:hidden}.fill{height:100%;background:#57d3bc}
            .line{display:flex;justify-content:space-between;font-size:14px}.status{color:#57d3bc}
            button{background:#57d3bc;color:#102238;border:0;border-radius:8px;padding:12px 18px;font-weight:700;cursor:pointer}button:focus-visible{outline:3px solid white;outline-offset:3px}button:disabled{opacity:.5;cursor:default}
            footer{display:flex;justify-content:space-between;gap:12px;margin-top:20px;color:#93aac8;font-size:13px}
            @media(max-width:850px){.metrics{grid-template-columns:repeat(2,1fr)}.body{grid-template-columns:1fr}main{padding:16px}header{align-items:flex-start}h1{font-size:22px}}
          </style>
          <main>
            <header><div><div class="eyebrow">Panelion</div><h1>生产运营总览</h1><p>通用演示工厂 · 日班 · 模拟数据</p></div><button type="button">模拟下一批</button></header>
            <section class="metrics" aria-label="生产指标">
              <article>计划产量<strong>1,080</strong><span>件 / 班次</span></article>
              <article>已完成<strong data-completed></strong><span>件 · 本班累计</span></article>
              <article>计划达成率<strong data-progress></strong><span>目标 100%</span></article>
              <article>综合合格率<strong>99.2%</strong><span class="status">质量稳定</span></article>
            </section>
            <section class="body"><div class="panel"><h2>产线进度</h2><div data-lines></div></div>
              <div class="panel"><h2>当班任务</h2><table><thead><tr><th>任务</th><th>数量</th><th>状态</th></tr></thead><tbody><tr><td>标准件组装</td><td>480</td><td class="status">生产中</td></tr><tr><td>组件装配</td><td>360</td><td class="status">生产中</td></tr><tr><td>出厂检测</td><td>240</td><td class="status">检测中</td></tr></tbody></table></div>
            </section><footer><span>数据来源：内置通用示例</span><span role="status" data-status></span></footer>
          </main>`;
        this.shadowRoot.querySelector("[data-completed]").textContent = completed.toLocaleString("en-US");
        this.shadowRoot.querySelector("[data-progress]").textContent = (completed / 1080 * 100).toFixed(1) + "%";
        this.shadowRoot.querySelector("[data-status]").textContent = "已模拟 " + this.batch + " 批";
        const container = this.shadowRoot.querySelector("[data-lines]");
        orders.forEach(order => {
          const done = Math.min(order.plan, order.done + this.batch * 4);
          const line = document.createElement("div");
          line.className = "line";
          line.textContent = `${order.name}　${done} / ${order.plan} 件　合格率 ${order.quality}`;
          const bar = document.createElement("div");
          bar.className = "bar";
          const fill = document.createElement("div");
          fill.className = "fill";
          fill.style.width = (done / order.plan * 100) + "%";
          bar.appendChild(fill);
          container.append(line, bar);
        });
        const button = this.shadowRoot.querySelector("button");
        button.disabled = this.batch >= 3;
        button.onclick = () => { this.batch += 1; this.render(); };
      }
    });
  }
}
