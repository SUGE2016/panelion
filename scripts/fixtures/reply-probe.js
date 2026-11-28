(function () {
  return {
    format: "custom-element", runtime: "vue2", tag: "panelion-reply-probe",
    install() {
      if (customElements.get("panelion-reply-probe")) return;
      customElements.define("panelion-reply-probe", class extends HTMLElement {
        connectedCallback() {
          this.attachShadow({mode: "open"});
          this.shadowRoot.innerHTML = '<label>Quantity <input aria-label="Quantity" type="number" value="7"></label><button>Calculate</button><output aria-label="Result">Waiting</output>';
          this.style.cssText = "display:block;padding:24px;background:white;color:#183560;font:18px sans-serif";
          const host = window.widgetHost, id = this.widgetProps.id;
          const input = this.shadowRoot.querySelector("input");
          host.setValue(id, 7);
          input.oninput = () => host.setValue(id, input.value === "" ? "" : Number(input.value));
          host.listen(id, ["calculated"], "in");
          this.receive = data => { this.shadowRoot.querySelector("output").textContent = String(data.value); };
          host.on({id, name: "in"}, this.receive);
          this.shadowRoot.querySelector("button").onclick = () => host.emit({id, name: "calculate"});
        }
        disconnectedCallback() {
          if (this.receive) window.widgetHost.off({id: this.widgetProps.id, name: "in"}, this.receive);
        }
      });
    }
  };
})();
