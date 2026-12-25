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
    return { value: "", configPlaceholder: "", configHidden: false, configIdle: true, submitKey: "Enter" };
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
      return fromConfig || fromProp || hint[this.submitKey];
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
      this.submitKey = ["Tab", "Either"].includes(saved.submitKey) ? saved.submitKey : "Enter";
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
    onInput(event) {
      const raw = event && event.target ? event.target.value : "";
      this.value = raw;
      this._fresh = false;
      const api = host();
      if (api.setValue) api.setValue(this.id, raw);
    },
    matchesSubmit(event) {
      if (!event || event.isComposing || event.repeat || event.defaultPrevented ||
          event.ctrlKey || event.metaKey || event.altKey || event.shiftKey) return false;
      if (event.key === "Tab") return this.submitKey === "Tab" || this.submitKey === "Either";
      return this.submitKey !== "Tab" && isEnter(event);
    },
    onKeydown(event) {
      if (!this.matchesSubmit(event) || !String(this.value || "").trim() || this._fresh) return;
      event.preventDefault();
      this.submit();
    },
    onIdleKey(event) {
      if (!this.wantIdle || !event || event.defaultPrevented || event.isComposing || event.ctrlKey || event.metaKey || event.altKey) return;
      if (isEditableTarget(event)) return;
      if (this.matchesSubmit(event)) {
        if (!String(this.value || "").trim() || this._fresh) return;
        event.preventDefault();
        this.submit();
        return;
      }
      if (!event.key || event.key.length !== 1) return;
      event.preventDefault();
      if (this._fresh) this.value = "";
      this._fresh = false;
      this.value += event.key;
      const api = host();
      if (api.setValue) api.setValue(this.id, this.value);
    },
    submit() {
      if (this.isDisabled) return;
      const value = String(this.value || "").trim();
      if (!value) return;
      const api = host();
      if (api.setValue) api.setValue(this.id, value);
      if (api.emit) api.emit({ id: this.id, name: "submit" });
      this._fresh = true;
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
