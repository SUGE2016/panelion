import service from '../api/request'
import router from '../router'
import Vue from 'vue';
import store from "../store/index.js";
import { getPageId, setPageId, appPath } from "./pageSession";

let v = new Vue();
const widget = {}
// 获取configtable配置数据
widget.getConfigTable = () => {
    let config_2021 = sessionStorage.getItem('config_2021') ? JSON.parse(sessionStorage.getItem('config_2021')) : {};
    return config_2021;
};
widget.padLeftZero = (str) => {
    return ('00' + str).substr(str.length)
}
// 转换时间
widget.formatDate = (date, fmt) => {
    if (/(y+)/.test(fmt)) {
        fmt = fmt.replace(RegExp.$1, (date.getFullYear() + '').substr(4 - RegExp.$1.length))
    }
    let o = {
        'M+': date.getMonth() + 1,
        'd+': date.getDate(),
        'h+': date.getHours(),
        'm+': date.getMinutes(),
        's+': date.getSeconds()
    }
    // 遍历这个对象
    for (let k in o) {
        if (new RegExp(`(${k})`).test(fmt)) {
            // console.log(`${k}`)
            let str = o[k] + ''
            fmt = fmt.replace(RegExp.$1, (RegExp.$1.length === 1) ? str : widget.padLeftZero(str))
        }
    }
    return fmt
};
// 获取组框架权限
widget.getAuthorities = () => {
    let authorities = sessionStorage.getItem('authorities') ? JSON.parse(sessionStorage.getItem('authorities')) : {};
    return authorities;
};

// 获取系统信息
widget.getSystemInfo = () => {
    let systemInfo = sessionStorage.getItem('systemInfo') ? JSON.parse(sessionStorage.getItem('systemInfo')) : {};
    return systemInfo;
};
// @deprecated 元件不得直接访问接口（只 emit 事件 / listen 结果，接口在 handler 侧）。
// 仅为 customer 包（DPS / GW / YL / WHZX）过渡保留，内建件与 window.widgetHost 都不再暴露它；宿主 commitWorkflow 内部用。
widget.service = service;

// 行内样式转rem的方法
widget.px2rem = (px) => {
    if (/%/ig.test(px)) { // 有百分号%，特殊处理，表述pc是一个有百分号的数，比如：90%
        return px
    } else {
        return (parseFloat(px) / 192) + 'rem' // 这里的37.5，和rootValue值对应
    }
};
// 截取一个字符传中间几位字符
widget.cutCharacter = (str, strlength) => {
    if (str) {
        let string = '';
        const index = (Math.floor(str.length / 2) - Math.floor(strlength / 2) - 1);
        string = str.slice(index, index + strlength);
        return ".." + string + "..";
    } else {
        return '';
    }

};
// 生产uuid
widget.uuid = () => {
    var temp_url = URL.createObjectURL(new Blob());
    var uuid = temp_url.toString(); // blob:https://xxx.com/b250d159-e1b6-4a87-9002-885d90033be3
    URL.revokeObjectURL(temp_url);
    return uuid.substr(uuid.lastIndexOf("/") + 1);
};
widget.openPage = (pageId, opts) => {
    const id = pageId == null ? "" : String(pageId);
    if (!id) {
        v.$message({
            message: "未找到相应跳转信息",
            type: "warning",
        });
        return;
    }
    setPageId(id);
    if (opts && opts.appId) {
        const selectAppInfo = localStorage.getItem("selectAppInfo")
            ? JSON.parse(localStorage.getItem("selectAppInfo"))
            : {};
        selectAppInfo.id = opts.appId;
        localStorage.setItem("selectAppInfo", JSON.stringify(selectAppInfo));
    }
    if (opts && opts.resetWidgets) {
        store.commit("SET_PAGE_DATAPROPERTIES", {});
        store.commit("SET_PAGE_DATAAll", {});
    }
    const path = appPath(id);
    const loc = { path };
    if (opts && opts.query) loc.query = opts.query;
    const cur = router.currentRoute;
    if (cur && cur.path === path && !(opts && opts.query)) return;
    const go = opts && opts.replace ? router.replace(loc) : router.push(loc);
    if (go && go.catch) go.catch(() => {});
};

// widgets 手动触发
widget.eventBus = (widgetId, eventName) => {
    v.$api.getEventByPageId({
        page: 1,
        size: 10000,
        eventName: "",
        pageId: getPageId(),
        appId: localStorage.getItem("selectAppInfo")
            ? JSON.parse(localStorage.getItem("selectAppInfo")).id
            : null,
        widgetId: widgetId,
    })
        .then(
            (res) => {
                const { code, message, result } = res;
                if (code == 0) {
                    const arr = result.filter(item => item.target.widgetId === widgetId && item.eventName === eventName);
                    const element = arr.length ? arr[0] : null
                    if (element && element.enabled !== false) {
                        if (element.handler == "refresh") {
                            const targets = (element.data && (element.data.targets || element.data.targetWidget)) || [];
                            targets.forEach((item) => {
                                v.$EventBus.$emit(item + "_refresh");
                            });
                        } else if (element.handler == "navigate") {
                            // 重新存储app，page数据
                            // const toPage = result.filter(item => item.widgetId === widgetId && item.eventName === eventName);
                            const pageId = element.data.pageId || element.data.toPageId;
                            if (pageId) {
                                widget.openPage(pageId, { appId: element.target.appId });
                            } else {
                                v.$message({
                                    message: "未找到相应跳转信息",
                                    type: "warning",
                                });
                            }
                        }
                    }
                }
            },
            (err) => {
                v.$message({
                    message: "操作失败",
                    type: "warning",
                });
                console.log("操作失败", err);
            }
        );
};
// 主框架触发的刷新和页面刷新
widget.handlerBus = (widgetId, eventName) => {
    let allEvent = store.state.widgets.pageEvent;
    const element = allEvent[widgetId + "_" + eventName]
    if (element && element.enabled !== false) {
        if (element.handler == "refresh") {
            const targets = (element.data && (element.data.targets || element.data.targetWidget)) || [];
            targets.forEach((item) => {
                v.$EventBus.$emit(item + "_refresh");
            });
        } else if (element.handler == "navigate") {
            // 重新存储app，page数据
            // const toPage = result.filter(item => item.widgetId === widgetId && item.eventName === eventName);
            /* 跳转到下一个页面 存储虚假路由 开始*/
            try {
                let virtualRouter = store.state.widgets.virtualRouterList ? store.state.widgets.virtualRouterList : [];
                const fromId = element.target.pageId;
                if (fromId) {
                    // 校验整个数组，去掉重复的值保留
                    virtualRouter = virtualRouter.filter(item => item != fromId)
                    virtualRouter.push(fromId);
                    store.commit('SET_VIRTUALROUTER_LIST', virtualRouter)
                }
            } catch (error) {
                v.$message({
                    message: error,
                    type: "warning",
                });
            }
            /* 跳转到下一个页面 存储虚假路由 结束*/
            const pageId = element.data.pageId || element.data.toPageId;
            if (pageId) {
                widget.openPage(pageId, {
                    appId: element.target.appId,
                    resetWidgets: true,
                });
            } else {
                v.$message({
                    message: "未找到相应跳转信息",
                    type: "warning",
                });
            }
        }
    }

}

// PDA点击返回键返回到上一个路由
widget.returnBus = () => {
    let virtualRouter = store.state.widgets.virtualRouterList ? store.state.widgets.virtualRouterList : [];
    if (virtualRouter.length) {
        widget.openPage(virtualRouter[virtualRouter.length - 1]);
        virtualRouter.pop();
        store.commit('SET_VIRTUALROUTER_LIST', virtualRouter ? virtualRouter : [])
    }
}

// 2023-3-10头部功能widget触发路由跳转
widget.routerPush = (name, queryObj) => {
    v.$api
        .getPageList({
            page: 0,
            size: 10000,
            name: null,
            disableSelect: false,
            isRemove: false,
            appId: localStorage.getItem("selectAppInfo")
                ? JSON.parse(localStorage.getItem("selectAppInfo")).id
                : null,
            type: 1,
        })
        .then(
            (res) => {
                const { code, message, result } = res;
                if (code == 0) {
                    if (result) {
                        // 重新存储app，page数据
                        const toPage = result.filter(item => item.name === name);
                        if (toPage.length) {
                            widget.openPage(toPage[0].id, {
                                appId: toPage[0].appId,
                                query: queryObj || undefined,
                                replace: !!queryObj,
                            });
                        } else {
                            v.$message({
                                message: "未找到相应跳转信息",
                                type: "warning",
                            });
                        }
                    }
                }
            },
            (err) => {
                v.$message({
                    message: "跳转页面失败",
                    type: "warning",
                });
                console.log("跳转页面失败", err);
            }
        );
};

// 主框架提供的弹出消息的方法
/*
 * 消息提示
 * @param {*} messageType 0 不弹框不提示只更新未读消息数量 消息内容
 * @param {*} messageType 1 仅提示 消息内容
 * @param {*} messageType 2 弹框提示 消息内容
 * @param {*} messageType 3 语音提示 消息内容
 * @param {*} messageType 4 语音提示加弹框提示 消息内容
 * @param {*} type 消息类型，默认success
 */

widget.showMessageHandler = (messageInfo) => {
    if (!messageInfo || !messageInfo.message) return;
    const { message } = messageInfo;
    var iconMap = {
        success: 'el-icon-success',  // Element UI成功图标
        warning: 'el-icon-warning',  // 警告图标
        error: 'el-icon-warning',      // 错误图标
        info: 'el-icon-info'         // 信息图标
    };
    var iconColorMap = {
        success: '#00E29D',  // Element UI成功图标
        warning: '#F8C443',  // 警告图标
        error: '#FF3439',      // 错误图标
        info: '#589CFF'         // 信息图标
    };
    var isMobile = window.innerWidth <= 412;

    if (message.messageType == 0) {
        // 不弹框不提示只更新未读消息数量
    } else if (message.messageType == 1) {
        // 仅提示
        const maxWidth = `${window.innerWidth * 0.8}px`;
        const maxHight = `${window.innerHeight * 0.8}px`;
        const messageStyle = {
            fontSize: '16px',
            maxWidth: isMobile ? '400PX' : maxWidth,         // 最大宽度限制为屏幕80%
            minWidth: isMobile ? '350PX' : '600px',          // 最小宽度防止过窄
            minHeight: isMobile ? '94px' : 'auto',          // 高度自适应
            maxHeight: isMobile ? maxHight : maxHight,          // 高度自适应
            lineHeight: '24px',         // 固定行高实现自然换行
            overflowY: 'auto',          // 内容过长时显示滚动条
            padding: isMobile ? '12px 16px' : '12PX 16PX',       // 添加内边距提升美观度
            whiteSpace: 'normal',        // 允许内容换行
            display: 'flex',
        };
        const type = message.messageStatus || 'info';  // 默认信息类型
        // 根据设备类型调整图标大小
        const iconSize = isMobile ? '30PX' : '30px';
        const h = v.$createElement;
        v.$message({
            iconClass: '123',
            type: message.messageStatus || 'success',
            duration: message.messageTime || 3000,
            message: h('div', { style: messageStyle }, [  // 外层容器使用div更灵活
                h('i', {
                    class: iconMap[type],
                    style: {
                        display: 'flex',
                        alignItems: 'center',
                        color: 'teal',
                        fontSize: iconSize,          // 响应式图标大小
                        marginRight: '8px',           // 图标与文字间距
                        color: iconColorMap[type],           // 图标与文字间距
                    }
                }, ''),  // 示例图标（可替换为项目实际使用的图标）
                h('span', {
                    style: {
                        display: 'flex',
                        alignItems: 'center',
                    }
                }, message.description)  // 消息内容自动换行
            ])
        });
    } else if (message.messageType == 2) {
        // 弹框提示 
        const type = message.messageStatus || 'info';  // 默认信息类型
        // 响应式样式配置
        const modalStyle = {
            maxWidth: isMobile ? '90%' : '600px',     // 移动端占屏90%，桌面端固定600px
            padding: isMobile ? '16PX' : '24px',       // 移动端内边距更小
            iconSize: isMobile ? '16PX' : '16px'       // 图标大小适配
        };

        const h = v.$createElement;
        v.$msgbox({
            title: `${type === 'error' ? '错误提示' :
                type === 'warning' ? '警告提示' :
                    type === 'success' ? '成功提示' : '系统提示'}`,  // 动态标题
            message: h('div', { style: 'display: flex; align-items: center; gap: 16px;' }, [  // 内容容器（图标+文字）
                h('i', {
                    class: iconMap[type],  // 根据类型显示图标
                    style: 'font-size: 24px; color: ' + iconColorMap[type] + ';'  // 图标颜色匹配类型
                }),
                h('div', { style: `flex: 1; line-height: 24px;font-size:${modalStyle.iconSize}` }, message.description)  // 消息详情内容
            ]),
            showCancelButton: false,  // 隐藏取消按钮
            confirmButtonText: '关闭',  // 确认按钮文本
            showClose: false,  // 禁止ESC关闭
            closeOnPressEscape: false,  // 禁止ESC关闭
            closeOnClickModal: false,  // 禁止点击遮罩关闭
            customClass: 'center-modal',  // 自定义类（可选，用于调整样式）
            beforeClose: (action, instance, done) => {  // 关闭前回调
                done();  // 直接关闭
            }
        });
    } else if (message.messageType == 4) {
        // console.log("执行音频内部的时间", v.$util.formatDate(new Date()));

        let messageData = null;
        if (message.data) {
            try {
                messageData = JSON.parse(message.data);
            } catch (err) {
                messageData = null;
            }
        }
        const payload = messageData && messageData.messageData ? messageData.messageData : {};
        const eventName = payload.eventName || 'voiceBroadcast';
        const dispatchCode = payload.targetCode || payload.mapCode;
        const dispatchEventKey = payload.eventKey || (dispatchCode ? `${dispatchCode}_${eventName}` : '');
        if (dispatchEventKey) {
            v.$EventBus.$emit(dispatchEventKey, {
                ...payload,
                targetCode: dispatchCode || payload.targetCode,
                mapCode: payload.mapCode,
                eventName,
                eventKey: dispatchEventKey,
                rawMessage: message,
                rawMessageInfo: messageInfo,
                description: payload.description || message.description || '',
            });
            return;
        }

        // 语音提示加弹框提示（优化自动播放限制）
        // 动态创建音频实例并存储引用
        const audio = new Audio();
        const audioConfig = window._config.audioConfig || {};
        audio.src = audioConfig[message.messageType] || '';  // 音频源地址;
        // 播放完成后自动清理（可选）
        audio.onended = () => {
            audio.src = ''; // 清空资源
            // 或直接置为 null（根据需求）
        };
        audio.play().catch(err => {
            console.log('音频播放失败:', err);
            console.log('音频播放失败:', err.message || '-');
            v.$message({
                message: '音频播放失败，请检查网络或浏览器设置',
                type: 'warning'
            });
        });
    }
};

// 主框架提供是全局刷新
widget.reload = null;
// 主框架提供的全屏
widget.fullScreen = null;
// 主框架提供的退出全屏
widget.exitScreen = null;
export default widget
