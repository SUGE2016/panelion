/**
 * 客户端事件同步器
 *
 * 等价于 demo/clientSync.tsx，负责把宿主壳子推过来的事件接到 ClientEventManager 上：
 *   1) 如果 window._tx 已就绪 → 立刻 setTx
 *   2) 否则装 Object.defineProperty setter 拦截 + 200ms 轮询双保险，
 *      捕获 _tx 注入的时机后再 setTx
 *
 * 同时为兼容老协议（宿主直接调 window.notify(data) / window.notifyConfig(data) 等），
 * 把这些 window 方法转发为 clientEventManager.emit(eventName, data)。
 * 这样老协议也归到统一总线，业务侧统一用 on('notify', cb) 监听。
 */

import clientEventManager from './ClientEventManager';

/**
 * 默认转发的老协议 window 方法名。
 * 收到 window.notify(data) 时等价于 emit('notify', data)。
 * 业务可以通过 startClientSync({ legacyWindowMethods: [...] }) 覆盖。
 */
const DEFAULT_LEGACY_METHODS = ['notify', 'notifyConfig'];

let started = false;
let pollerId = null;

/**
 * 安装 _tx 注入拦截器。
 * 用 Object.defineProperty setter 拦截 window._tx 赋值时机。
 * 返回是否安装成功（某些环境下 _tx 可能已经被 non-configurable 占用）。
 */
function installTxInterceptor(onTxReady) {
    try {
        const desc = Object.getOwnPropertyDescriptor(window, '_tx');
        if (desc && !desc.configurable) {
            return false;
        }

        let value;
        Object.defineProperty(window, '_tx', {
            configurable: true,
            enumerable: true,
            get: () => value,
            set: (v) => {
                value = v;
                // 还原成普通可写属性，避免后续访问继续走代理
                Object.defineProperty(window, '_tx', {
                    value: v,
                    writable: true,
                    enumerable: true,
                    configurable: true,
                });
                if (v) onTxReady(v);
            },
        });
        return true;
    } catch (e) {
        console.warn('[clientSync] 安装 _tx 拦截器失败:', e);
        return false;
    }
}

/**
 * 把老协议 window 方法转发到事件总线。
 * 仅在该 window 方法尚未存在时挂载（避免覆盖已有的业务实现）。
 *
 * 注意：index.vue 现有的 window.notify / window.notifyConfig 是直接覆盖式赋值，
 * 启动顺序上 startClientSync 会先于 index.vue.mounted 执行（在 main.js 注册），
 * 因此这里挂的"转发桩"会被 index.vue 的赋值替换；
 * 重构后的 index.vue 将不再覆盖 window.notify，由本桩负责转发，
 * 业务通过 clientEventManager.on('notify', ...) 订阅。
 */
function installLegacyForwarders(methodNames) {
    methodNames.forEach((name) => {
        const eventName = name; // 默认事件名 = 方法名，也可后续映射
        const existing = window[name];

        // 已经被业务代码占用：保留原行为，但仍把数据转发到总线
        // 这样既不打断老调用方，又能让新订阅者收到
        const forwarder = function (data) {
            try {
                if (typeof existing === 'function' && existing !== forwarder) {
                    existing.call(window, data);
                }
            } catch (err) {
                console.error(`[clientSync] 旧 window.${name} 执行异常:`, err);
            }
            clientEventManager.emit(eventName, data);
        };
        forwarder.__isClientSyncForwarder = true;

        // 用 defineProperty 装一个可被替换的转发器：
        // - 后续业务若再赋值 window.notify = fn，setter 会把 fn 当作"额外宿主回调"叠加在 forwarder 之上
        try {
            let cur = forwarder;
            Object.defineProperty(window, name, {
                configurable: true,
                enumerable: true,
                get: () => cur,
                set: (v) => {
                    if (typeof v === 'function' && !v.__isClientSyncForwarder) {
                        // 业务又给 window.<name> 赋值了一个函数：
                        // 包裹一层，调用时仍然 emit 到总线
                        const wrapped = function (data) {
                            try {
                                v.call(window, data);
                            } catch (err) {
                                console.error(`[clientSync] window.${name} 业务回调异常:`, err);
                            }
                            clientEventManager.emit(eventName, data);
                        };
                        wrapped.__isClientSyncForwarder = true;
                        cur = wrapped;
                    } else {
                        cur = v;
                    }
                },
            });
        } catch (e) {
            // 极端环境下 defineProperty 失败：回退为简单赋值（失去链式包裹能力）
            window[name] = forwarder;
        }
    });
}

/**
 * 启动客户端事件同步。
 * 应在应用启动早期调用一次（如 main.js 或 index.vue.created）。
 *
 * @param {Object} [options]
 * @param {string[]} [options.legacyWindowMethods] 需要转发为事件的 window 方法名，默认 ['notify','notifyConfig']
 * @param {number}   [options.pollIntervalMs]      轮询间隔，默认 200
 * @param {number}   [options.pollMaxMs]           最长轮询时长，默认 60_000；超过后停止以避免长期空转
 * @param {(tx:any)=>void} [options.onReady]      _tx 就绪后的回调（可选，做额外初始化）
 */
export function startClientSync(options = {}) {
    if (started) return;
    started = true;

    const {
        legacyWindowMethods = DEFAULT_LEGACY_METHODS,
        pollIntervalMs = 200,
        pollMaxMs = 60_000,
        onReady,
    } = options;

    if (typeof window === 'undefined') return;

    // 1) 老协议转发器：window.notify(data) → emit('notify', data)
    installLegacyForwarders(legacyWindowMethods);

    const handleReady = (tx) => {
        clientEventManager.setTx(tx);
        if (typeof onReady === 'function') {
            try {
                onReady(tx);
            } catch (err) {
                console.error('[clientSync] onReady 回调异常:', err);
            }
        }
    };

    // 2) _tx 已就绪 → 立刻同步
    if (window._tx) {
        handleReady(window._tx);
        return;
    }

    // 3) _tx 未就绪 → 装 setter 拦截器
    installTxInterceptor(handleReady);

    // 4) 双保险：轮询（防止 defineProperty 被环境策略限制 / 被覆盖失效）
    const startedAt = Date.now();
    pollerId = setInterval(() => {
        if (window._tx) {
            clearInterval(pollerId);
            pollerId = null;
            handleReady(window._tx);
            return;
        }
        if (Date.now() - startedAt > pollMaxMs) {
            clearInterval(pollerId);
            pollerId = null;
            // 不报错：宿主可能根本不走 _tx 协议，老协议 window.notify 仍然可用
        }
    }, pollIntervalMs);
}

/** 仅供测试/卸载场景使用 */
export function _resetClientSyncForTest() {
    started = false;
    if (pollerId) {
        clearInterval(pollerId);
        pollerId = null;
    }
}
