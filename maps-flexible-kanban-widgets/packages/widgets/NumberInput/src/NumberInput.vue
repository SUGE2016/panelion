<template>
  <section class="kb-widget">
    <input
      type="range"
      min="0"
      max="255"
      :value="number"
      :disabled="isDisabled"
      @input="onInput"
      @change="onChange"
    />
    <span>{{ number }}</span>
  </section>
</template>

<script>
import { isTrue } from "../../_config";
function host() {
  return window.widgetHost || {};
}

export default {
  name: "NumberInput",
  props: {
    id: { type: String, default: "" },
    pageId: { type: String, default: "" },
    widgetstate: { type: [Boolean, Number, String], default: false },
  },
  data() {
    return { number: 0 };
  },
  created() {
    this.publish(0);
  },
  computed: { isDisabled() { return isTrue(this.widgetstate); } },
  methods: {
    publish(value) {
      const n = Math.max(0, Math.min(255, Math.round(Number(value) || 0)));
      this.number = n;
      const api = host();
      if (api.setValue) api.setValue(this.id, n);
      return n;
    },
    onInput(event) {
      const raw = event && event.target ? event.target.value : 0;
      this.publish(raw);
    },
    onChange(event) {
      const n = this.publish(event && event.target ? event.target.value : this.number);
      const api = host();
      if (api.emit) api.emit({ id: this.id, name: "change", payload: n });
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
  padding: 8px 12px;
}
input[type="range"] {
  flex: 1;
  min-width: 0;
  height: 36px;
}
span {
  flex: none;
  width: 36px;
  font-size: 16px;
  font-weight: 650;
  text-align: right;
  color: #1f2937;
}
</style>
