const { createApp, h } = require("vue");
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
        const el = this;
        const root = document.createElement("div");
        root.style.cssText = "width:100%;height:100%;";
        this.appendChild(root);
        this._app = createApp({
          render: function render() {
            const on = el.widgetListeners || {};
            const props = Object.assign({}, el.widgetProps || {});
            Object.keys(on).forEach(function (name) {
              props["on" + name.charAt(0).toUpperCase() + name.slice(1)] = on[name];
            });
            return h(component, props);
          },
        });
        this._app.mount(root);
      }
      disconnectedCallback() {
        if (this._app) this._app.unmount();
        this._app = null;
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
