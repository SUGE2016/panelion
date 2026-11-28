import Vue from "vue";
import App from "./App.vue";
import store from "./store/index";
import router from "./router";
import VueI18n from 'vue-i18n'
import { readLocale } from './util/locale'
import api from "./api/api";
import util from "./util/util";
import widget from "./util/widgets";
import { installHost } from "./util/host";
import { installClientEvent, startClientSync } from "./util/clientEvent";
// 引入华泉自带依赖
import hqitPlugin from "hqit-plugin";
// 引入华泉权限路由
import { asyncRouterMap } from "./router";
// 引入page切割panel组件
import SlotTree from "./views/other/SlotTree.vue"
import Preview from "./views/other/Preview.vue"

// 引入X6
import * as X6 from "@antv/x6";
// 引入X6中vue节点
import '@antv/x6-vue-shape'
import Vuex from "vuex";
import axios from "axios";
import screenfull from "screenfull";

/* 将widget相关依赖注册到window上去 */
window.X6 = X6;
window.vuex = Vuex;
window.Axios = axios;
window.vue = Vue;
window.screenfull = screenfull;
/* 将widget相关依赖注册到window上去 */

import ElementUI from 'element-ui';
import 'element-ui/lib/theme-chalk/index.css';
Vue.use(ElementUI);

import ViewUI from 'view-design';
import 'view-design/dist/styles/iview.css';
Vue.use(ViewUI);

import 'vue-virtual-scroller/dist/vue-virtual-scroller.css'
import VueVirtualScroller from 'vue-virtual-scroller'
Vue.use(VueVirtualScroller);

const echarts = require("echarts")
Vue.prototype.$echarts = echarts

Vue.prototype.$api = api;
Vue.prototype.$util = util;
Vue.prototype.$widget = widget;

Vue.prototype.$copySuccess = () => {
    Message.success("复制成功！");
}
Vue.prototype.$copyError = () => {
    Message.warning("复制失败！");
}
// 注册一个全局组件
Vue.component(SlotTree.name,SlotTree)
Vue.component(Preview.name,Preview)

// 注册全局eventbus

Vue.prototype.$EventBus = new Vue();
installHost({
  Vue,
  store,
  widget,
  bus: Vue.prototype.$EventBus,
  runtimeBase: (process.env.BASE_URL || "./") + "widget-runtime/",
});

// 注册客户端事件订阅机制（this.$clientEvent / this.$onClient）
installClientEvent(Vue);
// 启动 _tx 注入捕获 + 老协议（window.notify / window.notifyConfig）转发
startClientSync();

// 引入全局的icon图标样式
import './assets/iconfont/iconfont.css'
import { routeDocumentTitle } from "./util/pageTitle";


Vue.config.productionTip = false;
Vue.use(hqitPlugin, {
    baseSize: 192,
    router,
    asyncRouterMap,
});
router.afterEach((to) => {
    document.title = routeDocumentTitle(to);
});
/* 引入多语言 开始*/
Vue.use(VueI18n)
const i18n = new VueI18n({
    locale: readLocale(),
    messages: {
      'zh': require('./lang/zh.js'),
      'en': require('./lang/en.js')
    },
    silentTranslationWarn: true
})
/* 引入多语言 结束*/

function showBootFault(detail) {
    if (document.getElementById("kanban-boot-fault")) return;
    const app = document.getElementById("app");
    if (app && app.childElementCount > 0) return;
    const node = document.createElement("div");
    node.id = "kanban-boot-fault";
    node.setAttribute("role", "alert");
    node.style.cssText = "position:fixed;inset:0;z-index:99999;display:flex;align-items:center;justify-content:center;padding:24px;background:#e6eef2;color:#1b242b;font-family:\"Noto Sans CJK SC\",\"Microsoft YaHei\",sans-serif;";
    const card = document.createElement("div");
    card.style.cssText = "width:min(480px,100%);padding:28px;background:#fff;border-radius:16px;box-shadow:0 18px 50px rgba(27,36,43,.08);";
    const title = document.createElement("h1");
    title.textContent = "页面没有打开";
    title.style.cssText = "margin:0;font-size:22px;line-height:1.4;";
    const text = document.createElement("p");
    text.textContent = detail || "看板页面没有显示出来。请刷新后再试。";
    text.style.cssText = "margin:10px 0 0;font-size:14px;line-height:1.6;color:#52606d;";
    const button = document.createElement("button");
    button.type = "button";
    button.textContent = "重新加载";
    button.style.cssText = "margin-top:18px;height:36px;padding:0 16px;border:0;border-radius:8px;background:#1f6feb;color:#fff;font-size:14px;cursor:pointer;";
    button.addEventListener("click", () => window.location.reload());
    card.append(title, text, button);
    node.appendChild(card);
    document.body.appendChild(node);
}

window.addEventListener("error", (event) => {
    showBootFault(event && event.message ? event.message : "");
});

new Vue({
    router,
    store,
    i18n,
    render: h => h(App)
}).$mount("#app");


