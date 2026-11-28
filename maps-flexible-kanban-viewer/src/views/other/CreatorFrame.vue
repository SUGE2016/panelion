<template>
  <iframe
    v-if="src"
    ref="frame"
    class="creator-frame"
    :src="src"
    title="Creator"
  ></iframe>
</template>

<script>
export default {
  name: "CreatorFrame",
  computed: {
    src() {
      const href = this.$route.query.href || sessionStorage.getItem("creatorHref") || "";
      const lang = sessionStorage.getItem("language") || this.$i18n.locale || "zh";
      if (!href) return "";
      if (/[?&]lang=/.test(href)) return href;
      const join = href.indexOf("?") >= 0 ? "&" : "?";
      return href + join + "lang=" + encodeURIComponent(lang);
    },
  },
};
</script>

<style scoped>
.creator-frame {
  display: block;
  width: 100%;
  height: calc(100vh - 92px);
  border: 0;
  background: #dce1e9;
}
</style>
