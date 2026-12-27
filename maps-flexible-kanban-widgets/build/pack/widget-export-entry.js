const loaded = require("__WIDGET_COMPONENT__");
const component = loaded && loaded.default ? loaded.default : loaded;
const name = __WIDGET_NAME__;
const tag = __WIDGET_TAG__;

function defineWidget(tag) {
  if (typeof customElements === "undefined") return;
  if (customElements.get(tag)) return;

  customElements.define(
    tag,
    class extends HTMLElement {
      connectedCallback() {
        const host = window.widgetHost || {};
        const Vue = host.Vue || window.vue || window.Vue;
        if (!Vue) {
          throw new Error("宿主未提供 Vue（window.widgetHost.Vue）");
        }
        const el = this;
        const root = document.createElement("div");
        root.style.cssText = "width:100%;height:100%;";
        this.appendChild(root);
        this._vm = new Vue({
          // 不注入 store：元件要属性走 host.getProperties(id)，要值走 host.getValue(id)
          render: function render(h) {
            return h(component, {
              props: el.widgetProps || {},
              on: el.widgetListeners || {},
            });
          },
        });
        this._vm.$mount(root);
      }
      disconnectedCallback() {
        if (this._vm) {
          this._vm.$destroy();
          this._vm = null;
        }
        while (this.firstChild) this.removeChild(this.firstChild);
      }
    }
  );
}

module.exports = {
  register: defineWidget,
  format: "custom-element",
  tag: tag,
  name: name,
};
