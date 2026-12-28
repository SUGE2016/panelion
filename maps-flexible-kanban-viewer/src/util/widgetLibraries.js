// The authenticated shell mounts both dashboards and editor previews. Register
// the legacy widget globals before either can mount, without loading them at sign-in.
import Vue from "vue";
import * as X6 from "@antv/x6";
import "@antv/x6-vue-shape";

window.X6 = X6;
Vue.prototype.$echarts = require("echarts");
