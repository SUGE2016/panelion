<template>
  <section class="kb-widget" :style="boxStyle">
    <img v-if="currentSrc" :src="currentSrc" alt="" @error="onError" />
  </section>
</template>

<script>
import { readConfig, watchConfig, payloadText, listenChannel, bindInbound } from "../../_config";

function toImgSrc(raw) {
  const s = raw == null ? "" : String(raw).trim();
  if (!s) return "";
  if (/^data:image\//i.test(s)) return s;
  if (/^(https?:|blob:)/i.test(s) || s.indexOf("//") === 0) return s;
  if (s.indexOf("/") === 0 || s.indexOf("./") === 0 || s.indexOf("../") === 0) return s;
  const compact = s.replace(/\s/g, "");
  if (/^[A-Za-z0-9+/]+=*$/.test(compact) && compact.length > 80) {
    return "data:image/png;base64," + compact;
  }
  if (s.indexOf("/") !== -1 || /\.(png|jpe?g|gif|webp|svg|bmp)(\?|#|$)/i.test(s)) return s;
  return "";
}

export default {
  name: "Image",
  props: {
    id: { type: String, default: "" },
    pageId: { type: String, default: "" },
    widgetstate: { type: [Boolean, Number, String], default: false },
    listen: { type: String, default: "" },
    listenEvent: { type: String, default: "" },
    src: { type: String, default: "" },
    placeholder: { type: String, default: "" },
    background: { type: String, default: "" },
    border: { type: String, default: "" },
  },
  data() {
    return {
      configSrc: "",
      configPlaceholder: "",
      configBackground: "",
      configBorder: "",
      heard: "",
      failed: {},
    };
  },
  computed: {
    currentSrc() {
      const list = [
        toImgSrc(this.heard),
        toImgSrc(this.configSrc || this.src),
        toImgSrc(this.configPlaceholder || this.placeholder),
      ];
      for (let i = 0; i < list.length; i++) {
        if (list[i] && !this.failed[list[i]]) return list[i];
      }
      return "";
    },
    boxStyle() {
      return {
        background: this.configBackground || this.background || "transparent",
        border: this.configBorder || this.border || "none",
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
      this.configSrc = saved.src != null ? String(saved.src) : "";
      this.configPlaceholder = saved.placeholder != null ? String(saved.placeholder) : "";
      this.configBackground = saved.background != null ? String(saved.background) : "";
      this.configBorder = saved.border != null ? String(saved.border) : "";
      this.failed = {};
    },
    unbindListen() {
      if (this._offListen) this._offListen();
      this._offListen = null;
    },
    bindListen() {
      this.unbindListen();
      this._offListen = bindInbound(this.id, listenChannel(this), (payload) => {
        const next = payloadText(payload);
        if (next) {
          this.heard = next;
          this.failed = {};
        }
      });
    },
    onError() {
      const src = this.currentSrc;
      if (!src) return;
      this.$set(this.failed, src, true);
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
  overflow: hidden;
}
img {
  max-width: 100%;
  max-height: 100%;
  object-fit: contain;
}
</style>
