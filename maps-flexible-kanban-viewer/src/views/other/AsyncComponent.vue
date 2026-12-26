<template>
  <div class="basecom">
    <component :key="registrationKey" v-if="url" :is="mode" v-bind="$attrs" v-on="$listeners">
    </component>
    <component :key="registrationKey" v-else :is="name" v-bind="$attrs" v-on="$listeners"> </component>
  </div>
</template>

<script>
import { loadWidget } from "../../util/loadWidget";
import { registerWidget, unregisterWidget } from "../../util/host";

function showWidgetErr(vm, text) {
  const now = Date.now();
  const prev = window.__kanbanFileErr || { key: "", at: 0 };
  if (text === prev.key && now - prev.at < 8000) return;
  window.__kanbanFileErr = { key: text, at: now };
  if (vm.$Message) vm.$Message.error({ content: text, duration: 8 });
}

export default {
  name: "AsyncComponent",
  props: {
    revision: [String, Number],
    url: {
      type: String,
      default: "",
    },
    name: {
      type: String,
      default: "",
    },
    // widget.json 的声明（随 Widget 目录下发）：宿主据此登记，未声明的 emit / listen 不转
    localInputs: { type: Array, default: () => [] },
    emits: {
      type: Array,
      default: () => [],
    },
    listens: {
      type: Array,
      default: () => [],
    },
  },
  inheritAttrs: true,
  computed: {
    registrationKey() {
      return JSON.stringify([this.$attrs.pageId, this.$attrs.id, this.localInputs, this.emits, this.listens]);
    },
  },
  created() {
    this.$watch("registrationKey", () => {
      if (this._releaseRegistration) this._releaseRegistration();
      this._releaseRegistration = registerWidget(this.$attrs.id, {
        pageId: this.$attrs.pageId, localInputs: this.localInputs,
        emits: this.emits, listens: this.listens,
      });
    }, { immediate: true });
  },
  beforeDestroy() {
    this.generation++;
    unregisterWidget(this.$attrs.id);
  },
  data() {
    return {
      generation: 0,
      mode: "",
    };
  },
  computed: {
    source() {
      if (!this.url || this.revision == null || this.revision === "") return this.url;
      const separator = this.url.includes("?") ? "&" : "?";
      return this.url + separator + "v=" + encodeURIComponent(this.revision);
    },
  },
  watch: {
    source: {
      immediate: true,
      async handler(source) {
        const current = ++this.generation;
        if (!source) {
          this.mode = "";
          return;
        }
        try {
          const next = await loadWidget(source, (path) => this.$api.getImgBase(path));
          if (current !== this.generation) return;
          if (this.mode) {
            this.mode = "";
            await this.$nextTick();
            if (current !== this.generation) return;
            unregisterWidget(this.$attrs.id);
          }
          registerWidget(this.$attrs.id, { emits: this.emits, listens: this.listens });
          this.mode = next;
        } catch (e) {
          if (current === this.generation) {
            showWidgetErr(this, (e && e.message) || "元件脚本加载失败");
          }
        }
      },
    },
  },
};
</script>
<style scoped>
.basecom {
  width: 100%;
  height: 100%;
}
</style>
