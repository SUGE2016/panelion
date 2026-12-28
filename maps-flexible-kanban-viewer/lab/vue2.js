// Compatibility entry. No imports from the Viewer shell, router or store.
import Vue from 'vue';
import Element from 'element-ui';
import 'element-ui/lib/theme-chalk/index.css';
import { legacyWidgetApi } from '../src/util/widgetLegacyApi';
Vue.use(Element);
Vue.prototype.$widget = legacyWidgetApi(window.legacyBus);
if (window.legacyBus.$api) Vue.prototype.$api = { getPageList: window.legacyBus.$api.getPageList };
Vue.prototype.$Message = window.legacyBus.$Message;
Vue.prototype.$EventBus = window.legacyBus;
Vue.prototype.$echarts = window.legacyBus.$echarts;
window.vue = Vue;
