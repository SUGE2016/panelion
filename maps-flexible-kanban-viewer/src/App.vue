<template>
  <div id="app" class="app">
    <router-view />
  </div>
</template>
<script>
export default {
  name: "App",
  data() {
    return {
    };
  },

  methods: {},
  created() { },
};
</script>
<style lang="scss">
html,
body {
  margin: 0;
  height: 100%;
  max-height: 100vh;
  overflow: hidden;
}

body {
  font-size: 16px;
}

#app {
  font-family: "PingFang SC", "Microsoft YaHei", "Noto Sans SC", sans-serif;
  -webkit-font-smoothing: auto;
  -moz-osx-font-smoothing: auto;
  text-align: center;
  color: #2c3e50;
  font-weight: 400;
  height: 100%;
  max-height: 100vh;
  overflow: hidden;
  background-color: #dce1e9;
}
</style>
