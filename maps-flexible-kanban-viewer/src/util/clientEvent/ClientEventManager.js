/**
 * 客户端事件总线（单例）
 *
 * 用途：统一接收来自后端 / 宿主壳子（Android、Electron、客户端容器等）推送的事件，
 *      并以"一个事件 → 多个订阅者"的形式 fan-out 给前端业务代码。
 *
 * 协议适配（两种宿主推送方式都走同一条总线）：
 *   1) 对象注入式：宿主在 window 上注入 _tx 对象，且 _tx.on(event, handler) 可用
 *      → 由 setTx() 接管，对底层"每个事件只注册一次"的统一分发器
 *   2) 直接调用式：宿主直接调用 window.notify(data) / window.notifyConfig(data) 等
 *      → 由 clientSync.js 把这些 window 方法转发为 emit(event, data)
 *
 * 与 demo/client-events.ts 等价；适配 Vue2 项目的写法。
 */

class ClientEventManager {
    constructor() {
        /** event -> Set<handler> */
        this.listeners = new Map();
        /** 已经向底层 _tx 注册过分发器的事件名 */
        this.registeredEvents = new Set();
        this.tx = null;
    }

    /**
     * 注入底层宿主对象（_tx）。
     * 调用后会把所有 pending 的事件向底层补绑分发器。
     */
    setTx(tx) {
        this.tx = tx;
        if (typeof console !== 'undefined') {
            console.log('[ClientEventManager] _tx 已就绪，绑定 pending 事件...');
        }
        this.bindPendingEvents();
    }

    /**
     * 业务订阅事件。
     * @param {string} event 事件名
     * @param {(data:any) => void} handler 回调
     * @returns {() => void} 取消订阅函数
     */
    on(event, handler) {
        if (typeof event !== 'string' || !event) {
            console.warn('[ClientEventManager] on() 事件名非法:', event);
            return () => { };
        }
        if (typeof handler !== 'function') {
            console.warn('[ClientEventManager] on() handler 必须是函数');
            return () => { };
        }
        if (!this.listeners.has(event)) {
            this.listeners.set(event, new Set());
        }
        this.listeners.get(event).add(handler);

        // 如果 _tx 已经就绪，立即向底层注册分发器（同一事件只注册一次）
        this.bindEventToTx(event);

        return () => this.off(event, handler);
    }

    /** 取消订阅 */
    off(event, handler) {
        const handlers = this.listeners.get(event);
        if (!handlers) return;
        handlers.delete(handler);
        if (handlers.size === 0) {
            this.listeners.delete(event);
        }
    }

    /**
     * 本地直接触发事件（fan-out 给所有订阅者）。
     * 用于：
     *   - clientSync 把 window.notify 这类"宿主直接调用"协议转发到总线
     *   - 单测 / 模拟后端事件
     */
    emit(event, payload) {
        const handlers = this.listeners.get(event);
        if (!handlers || handlers.size === 0) return;
        handlers.forEach((fn) => {
            try {
                fn(payload);
            } catch (err) {
                console.error(`[ClientEventManager] handler 执行异常 event=${event}:`, err);
            }
        });
    }

    /** 内部：把单个事件绑定到底层 _tx（保证只绑一次） */
    bindEventToTx(event) {
        if (!this.tx) return;
        if (this.registeredEvents.has(event)) return;
        if (typeof this.tx.on !== 'function') return;

        this.tx.on(event, (payload) => {
            this.emit(event, payload);
        });
        this.registeredEvents.add(event);
    }

    /** 内部：_tx 注入到位时，把已经在 pending 队列里的所有事件补绑 */
    bindPendingEvents() {
        if (!this.tx) return;
        for (const event of this.listeners.keys()) {
            this.bindEventToTx(event);
        }
    }
}

const clientEventManager = new ClientEventManager();

export default clientEventManager;
