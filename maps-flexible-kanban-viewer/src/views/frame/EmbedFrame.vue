<template>
  <div class="embed-stage">
    <div class="create-unsupported" v-if="isMobile">
      <p>{{ $t("createModeUnsupported") }}</p>
      <button type="button" @click="$router.push('/apps')">{{ $t("apps") }}</button>
    </div>
    <template v-else>
      <iframe
        v-show="activeKey === 'creator'"
        v-if="creatorSrc"
        ref="creator"
        class="embed-frame"
        :src="creatorSrc"
        title="Creator"
        @load="onReady('creator')"
      ></iframe>
      <iframe
        v-show="activeKey === 'manager'"
        v-if="managerSrc"
        ref="manager"
        class="embed-frame"
        :src="managerSrc"
        title="Manager"
        @load="onReady('manager')"
      ></iframe>
      <iframe
        v-for="id in embedIds"
        :key="'embed-' + id"
        v-show="activeKey === 'embed:' + id"
        class="embed-frame"
        v-bind="embedBind(id)"
        :title="embedTitle(id)"
      ></iframe>
    </template>
  </div>
</template>

<script>
import { pluginHref, pluginOriginOf } from "../../util/frameSrc";
import { embedIframeAttrs, buildEmbedSrc } from "../../util/pageEmbed";

export default {
  name: "EmbedFrame",
  inject: ["shellMenus"],
  data() {
    return {
      creatorBase: "",
      creatorOrigin: "",
      creatorSrc: "",
      creatorHash: "",
      creatorReady: false,
      pendingCreatorHash: "",
      managerBase: "",
      managerOrigin: "",
      managerSrc: "",
      managerHash: "",
      managerReady: false,
      pendingManagerHash: "",
      embedSrcById: {},
    };
  },
  computed: {
    isMobile() {
      return !!(typeof window !== "undefined" && window._config && window._config.PDAAPPInfo);
    },
    activeKey() {
      const frame = this.$route.meta && this.$route.meta.frame;
      if (frame === "embed" && !this.shellMenus.ready) return "";
      if (frame === "embed") return "embed:" + String(this.$route.params.id || "");
      return frame || "";
    },
    embedIds() {
      return Object.keys(this.embedSrcById);
    },
  },
  watch: {
    $route: {
      immediate: true,
      handler() {
        this.syncRoute();
      },
    },
  },
  created() {
    this.loadBases();
    this.refreshEmbeds();
    this.$EventBus.$on("kanban:locale", this.onLocale);
    this.$EventBus.$on("kanban:preview-closed", this.onPreviewClosed);
    this.$EventBus.$on("kanban:shell-embeds", this.refreshEmbeds);
  },
  beforeDestroy() {
    this.$EventBus.$off("kanban:locale", this.onLocale);
    this.$EventBus.$off("kanban:preview-closed", this.onPreviewClosed);
    this.$EventBus.$off("kanban:shell-embeds", this.refreshEmbeds);
  },
  methods: {
    lang() {
      return sessionStorage.getItem("language") || (this.$i18n && this.$i18n.locale) || "zh";
    },
    async loadBases() {
      try {
        const res = await this.$api.getNav();
        const body = res && res.result;
        if (!body) return;
        const creator = body.creator;
        if (creator && creator.enabled && creator.base) {
          this.creatorBase = creator.base;
          this.creatorOrigin = pluginOriginOf(creator.base);
        }
        const manager = body.manager;
        if (manager && manager.enabled && manager.base) {
          this.managerBase = manager.base;
          this.managerOrigin = pluginOriginOf(manager.base);
        }
        this.syncRoute();
      } catch (e) {
        /* nav 失败时不建 iframe */
      }
    },
    syncRoute() {
      const frame = this.$route.meta && this.$route.meta.frame;
      if (frame === "creator") this.ensure("creator", this.$route.meta.hash || "/apps");
      else if (frame === "manager") this.ensure("manager", this.$route.meta.hash || "/widgets");
      else if (frame === "embed") this.ensureEmbed(this.$route.params.id);
    },
    ensure(kind, hash) {
      if (kind === "manager") {
        if (!hash || !this.managerBase) return;
        if (!this.managerSrc) {
          this.managerSrc = pluginHref(this.managerBase, hash, this.lang());
          this.managerHash = hash;
          return;
        }
        if (this.managerHash === hash) return;
        this.managerHash = hash;
        if (this.managerReady) this.postNavigate("manager", hash);
        else this.pendingManagerHash = hash;
        return;
      }
      if (!hash || !this.creatorBase) return;
      if (!this.creatorSrc) {
        this.creatorSrc = pluginHref(this.creatorBase, hash, this.lang());
        this.creatorHash = hash;
        return;
      }
      if (this.creatorHash === hash) return;
      this.creatorHash = hash;
      if (this.creatorReady) this.postNavigate("creator", hash);
      else this.pendingCreatorHash = hash;
    },
    ensureEmbed(id) {
      if (!id || !this.shellMenus.ready) return;
      const item = this.shellMenus.items.filter(function (row) {
        return row.id === id;
      })[0];
      if (!item || item.visible === false) return;
      if (!this.embedSrcById[id]) {
        this.$set(this.embedSrcById, id, buildEmbedSrc({ options: { embed: item.embed } }));
      }
    },
    refreshEmbeds(resetId) {
      if (resetId) this.$delete(this.embedSrcById, resetId);
      const live = Object.create(null);
      this.shellMenus.items.forEach((item) => {
        if (item.visible === false) return;
        live[item.id] = buildEmbedSrc({ options: { embed: item.embed } });
      });
      Object.keys(this.embedSrcById).forEach((id) => {
        if (live[id] !== this.embedSrcById[id]) this.$delete(this.embedSrcById, id);
      });
      if (this.activeKey.indexOf("embed:") === 0) {
        this.ensureEmbed(this.$route.params.id);
      }
    },
    embedBind(id) {
      const item = this.shellMenus.items.filter(function (row) {
        return row.id === id;
      })[0] || { embed: {} };
      const attrs = embedIframeAttrs({ options: { embed: item.embed } });
      if (this.embedSrcById[id]) attrs.src = this.embedSrcById[id];
      return attrs;
    },
    embedTitle(id) {
      const item = this.shellMenus.items.filter(function (row) {
        return row.id === id;
      })[0];
      return (item && item.name) || id;
    },
    frameRef(kind) {
      return kind === "manager" ? this.$refs.manager : this.$refs.creator;
    },
    originOf(kind) {
      return kind === "manager" ? this.managerOrigin : this.creatorOrigin;
    },
    postNavigate(kind, hash) {
      const frame = this.frameRef(kind);
      const origin = this.originOf(kind);
      if (!frame || !frame.contentWindow || !origin) {
        if (kind === "manager") this.pendingManagerHash = hash;
        else this.pendingCreatorHash = hash;
        return;
      }
      frame.contentWindow.postMessage({ type: "kanban:navigate", hash: hash }, origin);
    },
    onReady(kind) {
      if (kind === "manager") {
        this.managerReady = true;
        if (this.pendingManagerHash) {
          const hash = this.pendingManagerHash;
          this.pendingManagerHash = "";
          this.postNavigate("manager", hash);
        }
        this.postLocale("manager");
        return;
      }
      this.creatorReady = true;
      if (this.pendingCreatorHash) {
        const hash = this.pendingCreatorHash;
        this.pendingCreatorHash = "";
        this.postNavigate("creator", hash);
      }
      this.postLocale("creator");
    },
    postLocale(kind, locale) {
      const lang = locale || this.lang();
      const targets = kind ? [kind] : ["creator", "manager"];
      targets.forEach((name) => {
        const frame = this.frameRef(name);
        const origin = this.originOf(name);
        if (!frame || !frame.contentWindow || !origin) return;
        frame.contentWindow.postMessage({ type: "kanban:locale", locale: lang }, origin);
      });
    },
    onLocale(locale) {
      this.postLocale(null, locale);
    },
    onPreviewClosed() {
      const frame = this.frameRef("creator");
      const origin = this.originOf("creator");
      if (frame && frame.contentWindow && origin) {
        frame.contentWindow.postMessage({ type: "kanban:preview-closed" }, origin);
      }
    },
  },
};
</script>

<style lang="scss" scoped>
.embed-stage {
  position: relative;
  flex: 1 1 auto;
  min-width: 0;
  min-height: 0;
  height: 100%;
  overflow: hidden;
  background: #dce1e9;
}

.embed-frame {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  border: 0;
  display: block;
  overflow: hidden;
  background: #dce1e9;
}

.create-unsupported {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: #dce1e9;
  color: #183560;
  font-size: 14px;
  line-height: 22px;
  text-align: center;

  p {
    max-width: 320px;
    margin: 0 0 16px;
  }

  button {
    height: 32px;
    padding: 0 16px;
    border: 0;
    border-radius: 4px;
    background: #183560;
    color: #fff;
    font-size: 14px;
    cursor: pointer;
  }
}
</style>
