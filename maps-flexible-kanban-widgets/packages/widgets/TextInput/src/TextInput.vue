<template>
  <section class="kb-widget" :class="{ 'is-hidden': hideField }" @click="focusField">
    <input
      ref="field"
      type="text"
      :value="value"
      :disabled="isDisabled"
      :placeholder="placeholderText"
      :class="{ 'sr-only': hideField }"
      @input="onInput"
      @keydown="onKeydown"
      @blur="resetSequence"
    />
  </section>
</template>

<script>
import { host, readConfig, watchConfig } from "../../_config";

function isTrue(value) {
  return value === true || value === "true" || value === 1 || value === "1";
}

function isFalse(value) {
  return value === false || value === "false" || value === 0 || value === "0";
}

function isEditableTarget(event) {
  const node = event && event.target;
  const el = node && node.nodeType === 1 ? node : node && node.parentElement;
  if (!el || typeof el.closest !== "function") return false;
  const hit = el.closest("input, textarea, select, [contenteditable], [contenteditable='true']");
  if (!hit) return false;
  if (hit.disabled || hit.readOnly) return false;
  return true;
}

function isEnter(event) {
  return event.key === "Enter" || event.key === "NumpadEnter" || event.code === "NumpadEnter";
}

export default {
  name: "TextInput",
  props: {
    id: { type: String, default: "" },
    pageId: { type: String, default: "" },
    widgetstate: { type: [Boolean, Number, String], default: false },
    placeholder: { type: String, default: "" },
  },
  data() {
    return { value: "", configPlaceholder: "", configHidden: false, configIdle: true, submitKey: "Enter",
      scanPrefix: "", scanSuffix: "", scanKeys: [] };
  },
  computed: {
    isDisabled() { return isTrue(this.widgetstate); },
    hideField() {
      return !this.isDisabled && this.configHidden;
    },
    wantIdle() {
      return !this.isDisabled && this.configIdle;
    },
    placeholderText() {
      const fromConfig = this.configPlaceholder && String(this.configPlaceholder).trim();
      const fromProp = this.placeholder && String(this.placeholder).trim();
      const hint = { Enter: "输入后回车", Tab: "输入后按 Tab", Either: "输入后按回车或 Tab" };
      return fromConfig || fromProp || hint[this.submitKey] || "请扫码";
    },
  },
  created() {
    this._onIdleKey = (event) => this.onIdleKey(event);
    this.loadConfig();
    this._offConfig = watchConfig(this.id, (next) => this.loadConfig(next));
  },
  mounted() {
    this.bindIdle();
  },
  watch: {
    wantIdle() {
      this.bindIdle();
    },
  },
  beforeDestroy() {
    this.unbindIdle();
    if (this._offConfig) this._offConfig();
  },
  methods: {
    loadConfig(next) {
      const saved = next && typeof next === "object" ? Object.assign({}, next, next.config || {}) : readConfig(this.id);
      this.configPlaceholder = saved.placeholder != null ? String(saved.placeholder) : "";
      this.configHidden = isTrue(saved.hidden);
      this.submitKey = ["Tab", "Either", "Custom", "Text"].includes(saved.submitKey) ? saved.submitKey : "Enter";
      this.scanPrefix = String(saved.scanPrefix || "");
      this.scanSuffix = String(saved.scanSuffix || "");
      this.scanKeys = String(saved.scanKeys || "").split(/\s+/).filter(Boolean);
      this.resetSequence();
      this.configIdle = saved.idleCapture == null ? true : !isFalse(saved.idleCapture);
    },
    bindIdle() {
      this.unbindIdle();
      if (!this.wantIdle || typeof window === "undefined") return;
      // Separately bundled widget instances share a single ordered list per window.
      const inputs = window.__kbIdleInputs || (window.__kbIdleInputs = new Set());
      inputs.add(this);
      this._idleBound = true;
      if (!window.__kbIdleTextInput) this.takeIdle();
    },
    takeIdle() {
      window.__kbIdleTextInput = this;
      window.addEventListener("keydown", this._onIdleKey, true);
    },
    unbindIdle() {
      if (!this._idleBound) return;
      this._idleBound = false;
      const inputs = window.__kbIdleInputs;
      inputs.delete(this);
      if (window.__kbIdleTextInput !== this) return;
      window.removeEventListener("keydown", this._onIdleKey, true);
      window.__kbIdleTextInput = null;
      const next = inputs.values().next().value;
      if (next) next.takeIdle();
    },
    focusField() {
      const el = this.$refs.field;
      if (el && typeof el.focus === "function") el.focus();
    },
    resetSequence() {
      this._keyIndex = 0;
    },
    payload() {
      const raw = String(this.value || "");
      if (!raw.startsWith(this.scanPrefix) || !raw.endsWith(this.scanSuffix)) return "";
      return raw.slice(this.scanPrefix.length, raw.length - this.scanSuffix.length).trim();
    },
    onInput(event) {
      this.resetSequence();
      this.value = event.target.value;
      this._fresh = false;
      if (this.submitKey === "Text" && this.scanSuffix && !event.isComposing && this.payload()) {
        this.submit();
        return;
      }
      const api = host();
      if (api.setValue) api.setValue(this.id, this.value);
    },
    consumeKey(event) {
      if (!event || this.isDisabled || event.isComposing || event.keyCode === 229 ||
          event.repeat || event.defaultPrevented || event.ctrlKey || event.metaKey ||
          event.altKey || event.shiftKey || this._fresh || !this.payload()) return false;
      const key = isEnter(event) ? "Enter" : event.key;
      if (this.submitKey === "Custom") {
        if (!this.scanKeys.length) return false;
        if (key !== this.scanKeys[this._keyIndex]) this.resetSequence();
        if (key !== this.scanKeys[this._keyIndex]) return false;
        event.preventDefault();
        if (++this._keyIndex === this.scanKeys.length) this.submit();
        return true;
      }
      if (this.submitKey === "Text") return false;
      if (this.submitKey === "Either" ? key !== "Enter" && key !== "Tab" : key !== this.submitKey) return false;
      event.preventDefault();
      this.submit();
      return true;
    },
    onKeydown(event) {
      this.consumeKey(event);
    },
    onIdleKey(event) {
      if (!this.wantIdle || !event || event.defaultPrevented || event.isComposing || event.keyCode === 229 ||
          event.repeat || event.ctrlKey || event.metaKey || event.altKey || isEditableTarget(event)) return;
      if (this.consumeKey(event)) return;
      if (!event.key || Array.from(event.key).length !== 1) return;
      event.preventDefault();
      this.onInput({ target: { value: (this._fresh ? "" : this.value) + event.key } });
    },
    submit() {
      if (this.isDisabled) return;
      const value = this.payload();
      if (!value) return;
      this.resetSequence();
      this.value = value;
      this._fresh = true;
      const field = this.$refs && this.$refs.field;
      if (field && field === document.activeElement) {
        field.value = value;
        field.select();
      }
      const api = host();
      if (api.setValue) api.setValue(this.id, value);
      if (api.emit) api.emit({ id: this.id, name: "submit" });
    },
  },
};
</script>

<style scoped>
.kb-widget {
  position: relative;
  width: 100%;
  height: 100%;
  box-sizing: border-box;
  display: flex;
  align-items: center;
  padding: 8px;
}
.kb-widget.is-hidden {
  padding: 0;
}
input {
  width: 100%;
  height: 36px;
  box-sizing: border-box;
  padding: 0 10px;
  font-size: 16px;
  border: 1px solid #d0d5dd;
  border-radius: 4px;
  background: #fff;
}
.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  border: 0;
}
</style>
