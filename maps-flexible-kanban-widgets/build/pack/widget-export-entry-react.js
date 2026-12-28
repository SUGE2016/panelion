const widgetProps = require("./widget-props");
const React = require("react");
const { createRoot } = require("react-dom/client");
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
        const root = document.createElement("div");
        root.style.cssText = "width:100%;height:100%;";
        this.appendChild(root);
        this._root = createRoot(root);
        this.refreshWidget();
      }
      refreshWidget() {
        if (this._root) this._root.render(React.createElement(component, widgetProps(this)));
      }
      disconnectedCallback() {
        if (this._root) this._root.unmount();
        this._root = null;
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
