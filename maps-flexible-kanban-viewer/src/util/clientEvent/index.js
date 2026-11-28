/**
 * 客户端事件订阅机制 - 统一入口
 *
 * 使用：
 *   1. main.js 启动时调用 installClientEvent(Vue) 完成全局注册
 *   2. 应用入口（main.js 或 index.vue.created）调用 startClientSync()
 *   3. 任意 Vue 组件可通过 this.$onClient(event, handler) 订阅
 *      或 this.$clientEvent.on/off/emit 直接拿到管理器
 *
 * 详细文档：docs/前后端通信-客户端事件订阅机制.md
 */

import clientEventManager from './ClientEventManager';
import { startClientSync } from './clientSync';
import ClientEventMixin from './clientEventMixin';

/**
 * 把客户端事件能力注册到 Vue（全局 mixin + 实例属性）。
 * 只需调用一次。
 */
export function installClientEvent(Vue) {
    if (Vue.__clientEventInstalled) return;
    Vue.__clientEventInstalled = true;

    Vue.prototype.$clientEvent = clientEventManager;
    Vue.mixin(ClientEventMixin);
}

export {
    clientEventManager,
    startClientSync,
    ClientEventMixin,
};

export default {
    install: installClientEvent,
    clientEventManager,
    startClientSync,
    ClientEventMixin,
};
