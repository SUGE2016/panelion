<template>
  <section class="kb-widget" :style="boxStyle">
    <div v-if="labelText" class="kb-label" :style="labelStyle">{{ labelText }}</div>
    <div class="kb-line" :style="lineStyle">{{ line }}</div>
  </section>
</template>

<script>
import { readConfig, watchConfig, payloadText, listenChannel, bindInbound } from "../../_config";

export default {
  name: "Text",
  props: {
    id: { type: String, default: "" },
    pageId: { type: String, default: "" },
    widgetstate: { type: [Boolean, Number, String], default: false },
    listen: { type: String, default: "" },
    listenEvent: { type: String, default: "" },
    text: { type: String, default: "" },
    placeholder: { type: String, default: "" },
    fontSize: { type: [Number, String], default: "" },
    color: { type: String, default: "" },
    background: { type: String, default: "" },
    textAlign: { type: String, default: "" },
    padding: { type: [Number, String], default: "" },
    label: { type: String, default: "" },
    labelSize: { type: [Number, String], default: "" },
    labelColor: { type: String, default: "" },
  },
  data() {
    return {
      configText: "",
      configPlaceholder: "",
      configFontSize: "",
      configColor: "",
      configBackground: "",
      configAlign: "",
      configPadding: "",
      configLabel: "",
      configLabelSize: "",
      configLabelColor: "",
      heard: "",
    };
  },
  computed: {
    line() {
      if (this.heard) return this.heard;
      const fromConfig = this.configText && String(this.configText).trim();
      const fromProp = this.text && String(this.text).trim();
      if (fromConfig || fromProp) return fromConfig || fromProp;
      const phConfig = this.configPlaceholder && String(this.configPlaceholder).trim();
      const phProp = this.placeholder && String(this.placeholder).trim();
      return phConfig || phProp || "文本占位";
    },
    labelText() {
      const fromConfig = this.configLabel && String(this.configLabel).trim();
      const fromProp = this.label && String(this.label).trim();
      return fromConfig || fromProp || "";
    },
    align() {
      return String(this.configAlign || this.textAlign || "center").toLowerCase();
    },
    boxStyle() {
      const size = Number(this.configFontSize || this.fontSize);
      const pad = Number(this.configPadding || this.padding);
      return {
        fontSize: (Number.isFinite(size) && size > 0 ? Math.round(size) : 16) + "px",
        color: this.configColor || this.color || "#18263C",
        background: this.configBackground || this.background || "transparent",
        padding: (Number.isFinite(pad) && pad >= 0 ? Math.round(pad) : 8) + "px",
      };
    },
    lineStyle() {
      const align = this.align;
      return {
        justifyContent: align === "right" ? "flex-end" : align === "center" ? "center" : "flex-start",
        textAlign: align === "right" || align === "center" ? align : "left",
      };
    },
    labelStyle() {
      const size = Number(this.configLabelSize || this.labelSize);
      const color = this.configLabelColor || this.labelColor;
      return {
        fontSize: (Number.isFinite(size) && size > 0 ? Math.round(size) : 12) + "px",
        color: color || "inherit",
        opacity: color ? 1 : 0.6,
      };
    },
  },
  created() {
    this.loadConfig();
    this._offConfig = watchConfig(this.id, (next) => this.loadConfig(next));
    this.bindListen();
  },
  watch: {
    listen() {
      this.bindListen();
    },
    listenEvent() {
      this.bindListen();
    },
  },
  beforeDestroy() {
    if (this._offConfig) this._offConfig();
    this.unbindListen();
  },
  methods: {
    loadConfig(next) {
      const saved = next && typeof next === "object" ? Object.assign({}, next, next.config || {}) : readConfig(this.id);
      this.configText = saved.text != null ? String(saved.text) : "";
      this.configPlaceholder = saved.placeholder != null ? String(saved.placeholder) : "";
      this.configFontSize = saved.fontSize != null ? saved.fontSize : "";
      this.configColor = saved.color != null ? String(saved.color) : "";
      this.configBackground = saved.background != null ? String(saved.background) : "";
      this.configAlign = saved.textAlign != null ? String(saved.textAlign) : "";
      this.configPadding = saved.padding != null ? saved.padding : "";
      this.configLabel = saved.label != null ? String(saved.label) : "";
      this.configLabelSize = saved.labelSize != null ? saved.labelSize : "";
      this.configLabelColor = saved.labelColor != null ? String(saved.labelColor) : "";
    },
    unbindListen() {
      if (this._offListen) this._offListen();
      this._offListen = null;
    },
    bindListen() {
      this.unbindListen();
      this._offListen = bindInbound(this.id, listenChannel(this), (payload) => {
        const next = payloadText(payload);
        if (next) this.heard = next;
      });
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
  flex-direction: column;
  justify-content: center;
}
.kb-label {
  flex: none;
  line-height: 1.2;
  text-align: left;
}
.kb-line {
  flex: 1;
  min-height: 0;
  display: flex;
  align-items: center;
}
</style>
