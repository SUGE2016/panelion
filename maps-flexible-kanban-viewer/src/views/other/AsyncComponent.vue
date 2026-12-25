<template>
  <div class="basecom">
    <component :key="registrationKey" v-if="url" :is="mode" v-bind="$attrs" v-on="$listeners">
    </component>
    <component :key="registrationKey" v-else :is="name" v-bind="$attrs" v-on="$listeners"> </component>
  </div>
</template>

<script>
import { evalWidgetPack, resolveWidgetExport } from "../../util/loadWidget";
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
    // 父组件提供请求地址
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
    unregisterWidget(this.$attrs.id);
  },
  data() {
    return {
      resData: "",
      mode: "",
    };
  },
  components: {},
  watch: {
    url: {
      immediate: true,
      async handler(val, oldVal) {
        if (!this.url) return;
        if (!window.SyncComponentCache) {
          window.SyncComponentCache = {};
        }
        if (!window.SyncComponentResolved) {
          window.SyncComponentResolved = {};
        }
        const ok = (res) => res && res.code === 0 && res.result;
        let res = window.SyncComponentCache[this.url]
          ? await window.SyncComponentCache[this.url]
          : null;
        if (!ok(res)) {
          delete window.SyncComponentCache[this.url];
          delete window.SyncComponentResolved[this.url];
          window.SyncComponentCache[this.url] = this.$api.getImgBase(this.url);
          res = await window.SyncComponentCache[this.url];
        }
        if (!ok(res)) {
          delete window.SyncComponentCache[this.url];
          console.warn("[widget] empty script", this.url);
          showWidgetErr(this, (res && res.message) || "元件脚本加载失败");
          return;
        }
        try {
          if (!window.SyncComponentResolved[this.url]) {
            window.SyncComponentResolved[this.url] = resolveWidgetExport(
              evalWidgetPack(res.result)
            );
          }
          this.mode = await window.SyncComponentResolved[this.url];
        } catch (e) {
          delete window.SyncComponentCache[this.url];
          delete window.SyncComponentResolved[this.url];
          console.warn("[widget] load failed", this.url, e && e.message);
          showWidgetErr(this, (e && e.message) || "元件脚本加载失败");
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
