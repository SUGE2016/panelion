<template>
  <div class="epf" :class="{ 'is-hold': dragging || resizing }" :style="wrapStyle">
    <div v-if="dragging || resizing" class="epf__shield" :class="{ 'is-resize': resizing }"></div>
    <div class="epf__bar" @pointerdown="onDragDown">
      <b>{{ currentLabel || label || "实时预览" }}</b>
      <select v-if="viewports.length > 1" :value="previewKey" @mousedown.stop @change="previewKey = $event.target.value">
        <option v-for="item in viewports" :key="item.width + 'x' + item.height" :value="item.width + 'x' + item.height">
          {{ item.width }} × {{ item.height }}
        </option>
      </select>
      <small v-else></small>
      <button type="button" @click="$emit('close')">关闭</button>
    </div>
    <div class="epf__body" ref="box" :style="themeStyle">
      <div class="epf__slot" :style="slotStyle">
        <div class="epf__page" :style="pageStyle">
          <Preview
            v-if="layout && layout.id"
            :treedata="layout"
            :pagestyle="pagestyle"
            :widgetstate="false"
            :MQState="MQState"
            :MQCount="MQCount"
          />
        </div>
      </div>
    </div>
    <div class="epf__resize" @pointerdown.stop.prevent="onResizeDown"></div>
  </div>
</template>

<script>
import Preview from "./Preview.vue";

function pageSize(page) {
  const options = (page && page.options) || {};
  const width = Number(options.width);
  const height = Number(options.height);
  return {
    width: width > 0 ? width : 1920,
    height: height > 0 ? height : 1080,
  };
}

function viewportKey(size) {
  return size && size.width + "x" + size.height;
}

function viewportLabel(size) {
  if (!size) return "";
  return size.width + " × " + size.height + " · " + (size.height > size.width ? "竖屏" : "横屏");
}

function listViewports(page) {
  const raw = (page && page.options && page.options.viewports) || [];
  const out = [];
  const seen = {};
  raw.forEach((item) => {
    const width = Number(item && item.width);
    const height = Number(item && item.height);
    if (!(width > 0) || !(height > 0)) return;
    const key = width + "x" + height;
    if (seen[key]) return;
    seen[key] = true;
    out.push({ width: width, height: height });
  });
  return out.length ? out : [pageSize(page)];
}

function findViewport(list, key) {
  return (list || []).filter((item) => viewportKey(item) === key)[0] || list[0];
}

function readRootFont() {
  if (typeof document === "undefined") return 192;
  const n = parseFloat(window.getComputedStyle(document.documentElement).fontSize);
  return n > 0 ? n : 192;
}

function stagePageStyle(size, fit, rootFont) {
  const width = Number(size && size.width) || 1920;
  const height = Number(size && size.height) || 1080;
  const root = Number(rootFont) > 0 ? Number(rootFont) : 192;
  const k = root / 192;
  const zoom = k > 0.01 ? Number(fit) / k : Number(fit) || 1;
  return {
    width: width * k + "px",
    height: height * k + "px",
    transform: "scale(" + zoom + ")",
    transformOrigin: "top left",
  };
}

export default {
  name: "EditorPreviewFloat",
  components: { Preview },
  props: ["page", "layout", "theme", "label", "MQState", "MQCount"],
  data() {
    return {
      left: 72,
      top: 88,
      boxW: 960,
      boxH: 540,
      previewKey: "",
      dragging: false,
      resizing: false,
      rootFont: 192,
    };
  },
  computed: {
    viewports() {
      return listViewports(this.page);
    },
    size() {
      return findViewport(this.viewports, this.previewKey) || pageSize(this.page);
    },
    currentLabel() {
      return viewportLabel(this.size);
    },
    pagestyle() {
      return (this.page && this.page.styles) || {};
    },
    themeStyle() {
      return this.theme || {};
    },
    wrapStyle() {
      return {
        left: this.left + "px",
        top: this.top + "px",
        width: this.boxW + "px",
        height: this.boxH + "px",
      };
    },
    scale() {
      const size = this.size;
      if (!size.width || !size.height) return 1;
      return Math.min(this.boxW / size.width, (this.boxH - 36) / size.height, 1);
    },
    slotStyle() {
      return {
        width: Math.round(this.size.width * this.scale) + "px",
        height: Math.round(this.size.height * this.scale) + "px",
      };
    },
    pageStyle() {
      return stagePageStyle(this.size, this.scale, this.rootFont);
    },
  },
  methods: {
    syncRootFont() {
      this.rootFont = readRootFont();
    },
    syncPreviewKey() {
      if (this.previewKey && this.viewports.some((item) => viewportKey(item) === this.previewKey)) return;
      const key = viewportKey(pageSize(this.page));
      const hit = this.viewports.some((item) => viewportKey(item) === key);
      this.previewKey = hit ? key : viewportKey(this.viewports[0]);
    },
    holdPointer(event) {
      const el = event.currentTarget;
      this._holdEl = el;
      this._holdPid = event.pointerId;
      if (el && el.setPointerCapture) {
        try {
          el.setPointerCapture(event.pointerId);
        } catch (e) { /* ignore */ }
      }
    },
    releasePointer() {
      if (this._holdEl && this._holdPid != null && this._holdEl.releasePointerCapture) {
        try {
          this._holdEl.releasePointerCapture(this._holdPid);
        } catch (e) { /* ignore */ }
      }
      this._holdEl = null;
      this._holdPid = null;
    },
    bindHold(move, up) {
      window.addEventListener("pointermove", move);
      window.addEventListener("pointerup", up);
      window.addEventListener("pointercancel", up);
    },
    unbindHold(move, up) {
      window.removeEventListener("pointermove", move);
      window.removeEventListener("pointerup", up);
      window.removeEventListener("pointercancel", up);
    },
    onDragDown(event) {
      if (event.button !== 0) return;
      if (event.target && event.target.closest && event.target.closest("select, button")) return;
      event.preventDefault();
      this.dragging = true;
      this._drag = { x: event.clientX - this.left, y: event.clientY - this.top };
      this.holdPointer(event);
      this.bindHold(this.onDragMove, this.onDragUp);
    },
    onDragMove(event) {
      if (!this._drag) return;
      this.left = Math.max(8, event.clientX - this._drag.x);
      this.top = Math.max(8, event.clientY - this._drag.y);
    },
    onDragUp() {
      this.dragging = false;
      this._drag = null;
      this.releasePointer();
      this.unbindHold(this.onDragMove, this.onDragUp);
    },
    onResizeDown(event) {
      if (event.button !== 0) return;
      event.preventDefault();
      this.resizing = true;
      this._resize = { x: event.clientX, y: event.clientY, w: this.boxW, h: this.boxH };
      this.holdPointer(event);
      this.bindHold(this.onResizeMove, this.onResizeUp);
    },
    onResizeMove(event) {
      if (!this._resize) return;
      const ratio = this.size.width / this.size.height;
      let w = Math.max(320, this._resize.w + (event.clientX - this._resize.x));
      let h = Math.round(w / ratio) + 36;
      if (h < 220) {
        h = 220;
        w = Math.round((h - 36) * ratio);
      }
      this.boxW = w;
      this.boxH = h;
    },
    onResizeUp() {
      this.resizing = false;
      this._resize = null;
      this.releasePointer();
      this.unbindHold(this.onResizeMove, this.onResizeUp);
    },
  },
  watch: {
    page: {
      immediate: true,
      handler() {
        this.syncPreviewKey();
      },
    },
  },
  mounted() {
    this.syncRootFont();
    window.addEventListener("resize", this.syncRootFont);
  },
  beforeDestroy() {
    window.removeEventListener("resize", this.syncRootFont);
    this.onDragUp();
    this.onResizeUp();
  },
};
</script>

<style lang="scss" scoped>
.epf {
  position: fixed;
  z-index: 3200;
  display: flex;
  flex-direction: column;
  min-width: 320PX;
  min-height: 220PX;
  background: #1b2430;
  box-shadow: 0 12PX 40PX rgba(24, 53, 96, 0.28);
  border: 1PX solid #183560;
}

.epf.is-hold {
  user-select: none;
}

.epf__shield {
  position: fixed;
  inset: 0;
  z-index: 1;
  cursor: move;
}

.epf__shield.is-resize {
  cursor: nwse-resize;
}

.epf__bar {
  flex: none;
  height: 36PX;
  padding: 0 10PX;
  display: flex;
  align-items: center;
  gap: 8PX;
  color: #fff;
  background: #183560;
  cursor: move;
  user-select: none;

  b {
    font-size: 13px;
    font-weight: 600;
  }

  select {
    height: 24PX;
    min-width: 140PX;
    padding: 0 6PX;
    border: 0;
    color: #183560;
    background: #fff;
    font-size: 12px;
  }

  small {
    flex: 1;
    min-width: 0;
    font-size: 12px;
    opacity: 0.78;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  button {
    height: 24PX;
    padding: 0 8PX;
    border: 0;
    color: #183560;
    background: #fff;
    cursor: pointer;
  }
}

.epf__body {
  flex: 1;
  min-height: 0;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #c5ced8;
}

.epf__slot {
  position: relative;
  flex: none;
}

.epf__page {
  position: absolute;
  top: 0;
  left: 0;
}

.epf__resize {
  position: absolute;
  right: 0;
  bottom: 0;
  z-index: 2;
  width: 28PX;
  height: 28PX;
  cursor: nwse-resize;
  touch-action: none;
}

.epf__resize::after {
  content: "";
  position: absolute;
  right: 0;
  bottom: 0;
  width: 14PX;
  height: 14PX;
  background: linear-gradient(135deg, transparent 50%, #589cff 50%);
  pointer-events: none;
}
</style>
