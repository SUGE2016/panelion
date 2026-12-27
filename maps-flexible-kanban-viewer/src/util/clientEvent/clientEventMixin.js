import { reportWarning } from "@/util/diagnostics";
/**
 * Vue2 客户端事件订阅混入
 *
 * 等价于 demo/useClientEvent.ts。
 * 在任意 Vue 组件里通过 this.$onClient(event, handler) 订阅，
 * 组件销毁（beforeDestroy）时自动 off，避免内存泄漏。
 *
 * 设计原则补充：
 *   - 主框架级别（index.vue / Page.vue 等）使用本混入直接订阅。
 *   - 远程 widget 不直接订阅 ClientEventManager，由主框架订阅后通过
 *     现有 $EventBus / Vuex / props 转发，保持"主框架接收再分发给 widget"的原则。
 */

import clientEventManager from './ClientEventManager';

const SUBS_KEY = '__clientEventUnsubs__';

export const ClientEventMixin = {
    methods: {
        /**
         * 订阅客户端事件，组件销毁时自动取消。
         * @param {string} event 事件名
         * @param {(data:any)=>void} handler 回调
         * @returns {() => void} 取消订阅函数（一般不需要手动调）
         */
        $onClient(event, handler) {
            const unsub = clientEventManager.on(event, handler);
            if (!this[SUBS_KEY]) this[SUBS_KEY] = [];
            this[SUBS_KEY].push(unsub);
            return unsub;
        },
    },
    beforeDestroy() {
        const subs = this[SUBS_KEY];
        if (Array.isArray(subs)) {
            subs.forEach((unsub) => {
                try {
                    unsub();
                } catch (err) {
                    reportWarning("unsubscribe");
                }
            });
            this[SUBS_KEY] = null;
        }
    },
};

export default ClientEventMixin;
