<template>
  <section class="kb-widget">
    <label v-if="labelText" class="kb-label">{{ labelText }}</label>
    <select
      :value="selectValue"
      :disabled="isDisabled"
      :multiple="isMultiple"
      @change="onChange"
    >
      <option v-if="showBlank" value="">{{ placeholderText }}</option>
      <option v-for="item in items" :key="String(item.key)" :value="String(item.key)">{{ item.label }}</option>
    </select>
  </section>
</template>

<script>
import { host, readConfig, watchConfig, listenChannel, bindInbound } from "../../_config";

function isTrue(value) {
  return value === true || value === "true" || value === 1 || value === "1";
}

function normalizeOptions(raw) {
  let list = raw;
  if (typeof list === "string") {
    const text = list.trim();
    if (!text) return [];
    try {
      list = JSON.parse(text);
    } catch (err) {
      return [];
    }
  }
  if (!Array.isArray(list)) return [];
  return list
    .map((item) => {
      if (item == null) return null;
      if (typeof item !== "object") return { key: String(item), label: String(item) };
      const key = item.key != null ? item.key : item.id != null ? item.id : item.value;
      if (key == null) return null;
      const label =
        item.label != null
          ? item.label
          : item.name != null
            ? item.name
            : item.value != null && item.key != null
              ? item.value
              : key;
      return { key, label: String(label) };
    })
    .filter(Boolean);
}

function payloadOptions(payload) {
  if (Array.isArray(payload)) return payload;
  const data = payload && typeof payload === "object" ? payload.data || payload : null;
  if (!data || typeof data !== "object") return null;
  if (Array.isArray(data.options)) return data.options;
  if (Array.isArray(data.list)) return data.list;
  return null;
}

function payloadCurrent(payload) {
  if (payload == null || typeof payload !== "object") return undefined;
  const data = payload.data && typeof payload.data === "object" ? payload.data : payload;
  if (data.current !== undefined) return data.current;
  if (data.value !== undefined && !Array.isArray(payload)) return data.value;
  return undefined;
}

export default {
  name: "Select",
  props: {
    id: { type: String, default: "" },
    pageId: { type: String, default: "" },
    widgetstate: { type: [Boolean, Number, String], default: false },
    listen: { type: String, default: "" },
    listenEvent: { type: String, default: "" },
    label: { type: String, default: "" },
    placeholder: { type: String, default: "" },
    options: { type: [String, Array], default: "" },
    multiple: { type: [Boolean, String, Number], default: false },
    disabled: { type: [Boolean, String, Number], default: false },
    clearable: { type: [Boolean, String, Number], default: true },
  },
  data() {
    return {
      configLabel: "",
      configPlaceholder: "",
      configOptions: "",
      configMultiple: false,
      configDisabled: false,
      configClearable: true,
      heardOptions: null,
      value: "",
    };
  },
  computed: {
    isMultiple() {
      return isTrue(this.configMultiple || this.multiple);
    },
    isDisabled() {
      return isTrue(this.widgetstate) || isTrue(this.configDisabled || this.disabled);
    },
    canClear() {
      if (this.clearable === false || this.clearable === "false" || this.clearable === 0) return false;
      return this.configClearable !== false;
    },
    labelText() {
      return String(this.configLabel || this.label || "").trim();
    },
    placeholderText() {
      return String(this.configPlaceholder || this.placeholder || "请选择").trim() || "请选择";
    },
    staticItems() {
      return normalizeOptions(this.configOptions || this.options);
    },
    items() {
      if (this.heardOptions) return normalizeOptions(this.heardOptions);
      return this.staticItems;
    },
    showBlank() {
      return !this.isMultiple && this.canClear;
    },
    selectValue() {
      if (this.isMultiple) return Array.isArray(this.value) ? this.value.map(String) : [];
      return this.value == null ? "" : String(this.value);
    },
  },
  created() {
    this.loadConfig();
    this._offConfig = watchConfig(this.id, (next) => this.loadConfig(next));
    this.bindListen();
    if (!this.staticItems.length && !this.widgetstate) this.emitInit();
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
      this.configLabel = saved.label != null ? String(saved.label) : "";
      this.configPlaceholder = saved.placeholder != null ? String(saved.placeholder) : "";
      this.configOptions = saved.options != null ? saved.options : "";
      this.configMultiple = isTrue(saved.multiple);
      this.configDisabled = isTrue(saved.disabled);
      this.configClearable = saved.clearable == null ? true : isTrue(saved.clearable);
      if (this.configMultiple && !Array.isArray(this.value)) this.value = [];
    },
    unbindListen() {
      if (this._offListen) this._offListen();
      this._offListen = null;
      const api = host();
      if (api.off && this._onInit) api.off({ id: this.id, name: "init" }, this._onInit);
      this._onInit = null;
    },
    bindListen() {
      this.unbindListen();
      if (!this.id) return;
      this._onInit = (payload) => this.onResult(payload);
      const api = host();
      if (api.on) api.on({ id: this.id, name: "init" }, this._onInit);
      this._offListen = bindInbound(this.id, listenChannel(this), (payload) => this.onResult(payload));
    },
    onResult(payload) {
      const options = payloadOptions(payload);
      if (options) this.heardOptions = options;
      const current = payloadCurrent(payload);
      if (current !== undefined) {
        this.value = this.isMultiple && !Array.isArray(current) ? [].concat(current) : current;
        const api = host();
        if (api.setValue) api.setValue(this.id, this.value);
      }
    },
    emitInit() {
      const api = host();
      if (api.emit) api.emit({ id: this.id, name: "init" });
    },
    onChange(event) {
      if (this.widgetstate) return;
      const el = event && event.target;
      let next;
      if (this.isMultiple) {
        next = el ? Array.prototype.filter.call(el.options, (o) => o.selected && o.value !== "").map((o) => o.value) : [];
      } else {
        next = el ? el.value : "";
      }
      this.value = next;
      const api = host();
      if (api.setValue) api.setValue(this.id, next);
      if (api.emit) api.emit({ id: this.id, name: "change" });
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
  gap: 8px;
  padding: 8px;
}
.kb-label {
  flex: none;
  font-size: 16px;
  color: #18263c;
  white-space: nowrap;
}
select {
  flex: 1;
  min-width: 0;
  height: 36px;
  box-sizing: border-box;
  padding: 0 10px;
  font-size: 16px;
  border: 1px solid #d0d5dd;
  border-radius: 4px;
  background: #fff;
  color: #18263c;
}
select[multiple] {
  height: auto;
  min-height: 72px;
  padding: 4px;
}
select:disabled {
  opacity: 0.6;
}
</style>
