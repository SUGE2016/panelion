<template>
  <section class="kb-widget" :style="boxStyle">
    <button type="button" :style="btnStyle" :disabled="busy || isDisabled" @click="onClick">{{ label }}</button>
  </section>
</template>

<script>
import { isTrue } from "../../_config";
import { host, readConfig, watchConfig } from "../../_config";

export default {
  name: "Button",
  props: {
    id: { type: String, default: "" },
    pageId: { type: String, default: "" },
    widgetstate: { type: [Boolean, Number, String], default: false },
    text: { type: String, default: "" },
    background: { type: String, default: "" },
    color: { type: String, default: "" },
    fontSize: { type: [Number, String], default: 0 },
    align: { type: String, default: "" },
  },
  data() {
    return { busy: false, configText: "", configBackground: "", configColor: "", configFontSize: 0, configAlign: "" };
  },
  computed: {
    isDisabled() { return isTrue(this.widgetstate); },
    label() {
      const fromConfig = this.configText && String(this.configText).trim();
      const fromProp = this.text && String(this.text).trim();
      return fromConfig || fromProp || "按钮";
    },
    boxStyle() {
      const align = this.configAlign || this.align || "center";
      const map = { left: "flex-start", right: "flex-end" };
      return { justifyContent: map[align] || "center" };
    },
    btnStyle() {
      const size = Number(this.configFontSize || this.fontSize) || 16;
      return {
        background: this.configBackground || this.background || "#2946b6",
        color: this.configColor || this.color || "#fff",
        fontSize: size + "px",
        height: Math.round(size * 2.25) + "px",
        minWidth: Math.round(size * 4.5) + "px",
      };
    },
  },
  created() {
    this.loadConfig();
    this._offConfig = watchConfig(this.id, (next) => this.loadConfig(next));
  },
  beforeDestroy() {
    if (this._offConfig) this._offConfig();
  },
  methods: {
    loadConfig(next) {
      const saved = next && typeof next === "object" ? Object.assign({}, next, next.config || {}) : readConfig(this.id);
      this.configText = saved.text != null ? String(saved.text) : "";
      this.configBackground = saved.background != null ? String(saved.background) : "";
      this.configColor = saved.color != null ? String(saved.color) : "";
      this.configFontSize = saved.fontSize != null ? Number(saved.fontSize) || 0 : 0;
      this.configAlign = saved.align != null ? String(saved.align) : "";
    },
    onClick() {
      if (this.isDisabled || this.busy) return;
      const api = host();
      if (!api.emit) return;
      this.busy = true;
      api.emit({ id: this.id, name: "click" });
      this.busy = false;
    },
  },
};
</script>

<style scoped>
.kb-widget {
  width: 100%;
  height: 100%;
  box-sizing: border-box;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 8px;
}
button {
  padding: 0 1em;
  font-weight: 600;
  border: 0;
  border-radius: 4px;
  cursor: pointer;
}
button:disabled {
  opacity: 0.6;
  cursor: default;
}
</style>
