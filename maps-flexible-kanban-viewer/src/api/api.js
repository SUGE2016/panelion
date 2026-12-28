import service from './request'
const prefix = window._config.baseUrl;
export default {

    /* 柔性看板接口 开始*/
    loginApi(data) {
        return service({
            url: `${prefix}/auth/login`,
            method: 'post',
            data
        })
    },
    getSsoConfig() {
        return service({
            url: `${prefix}/auth/sso`,
            method: 'get',
        })
    },
    logoutApi() {
        return service({
            url: `${prefix}/auth/logout`,
            timeout: 6000,
            method: 'post',
        })
    },
    getShellEmbeds(visibleOnly = true) {
        return service({ url: prefix + "/settings/shell-embeds", method: "get", params: { visibleOnly } })
    },
    saveShellEmbed(data) {
        const path = data.id ? "/" + encodeURIComponent(data.id) : "";
        return service({ url: prefix + "/settings/shell-embeds" + path, method: data.id ? "put" : "post", data })
    },
    deleteShellEmbed(id) {
        return service({ url: prefix + "/settings/shell-embeds/" + encodeURIComponent(id), method: "delete" })
    },
    getNav() {
        return service({
            url: `${prefix}/nav`,
            method: 'get',
        })
    },
    getUser() {
        const userID = sessionStorage.getItem("userId");
        if (!userID) {
            return Promise.resolve({ code: -1, result: null });
        }
        return service({
            url: `${prefix}/user/detail`,
            method: 'get',
            params: { userID }
        })
    },
    getPanelByPageId(params) {
        // 获取页面槽位树
        return service({
            url: `${prefix}/panels`,
            method: 'get',
            params
        })
    },
    // 槽位树接口结束


    // 页面管理模块开始
    getPage(pageId) {
        return service({
            url: `${prefix}/pages/${encodeURIComponent(pageId)}`,
            method: 'get',
        })
    },
    getPageList(params) {
        // 页面
        return service({
            url: `${prefix}/pages`,
            method: 'get',
            params
        })
    },


    // App管理相关接口开始
    importAppPackage(data) {
        return service({
            url: `${prefix}/app/package`,
            method: 'post',
            data,
            timeout: 120000,
        })
    },
    getAppList(params) {
        // 获取app list
        return service({
            url: `${prefix}/app/list`,
            method: 'get',
            params,
        })
    },
    // 获取Applist
    // App管理相关接口结束

    // 路由配置相关接口
    getRouterbypageId(params) {
        // 获取app routerlist
        return service({
            url: `${prefix}/app/route`,
            method: 'get',
            params,
        })
    },
    getImgBase: (url) => {
        // 获取widget js文件
        return service({
            url: prefix + url,
            method: 'get',
        })
    },
    /* 柔性看板接口 结束*/
    // 路由配置相关接口
    getEventByPageId(params) {
        // 获取app 事件列表
        return service({
            url: `${prefix}/app/event`,
            method: 'get',
            params: { ...params, published: true },
        })
    },

    // widget提交事件接口
    submitEvent() {
        // widget提交事件接口
        return service({
            url: `${prefix}/widgets/event`,
            method: 'post',
            data
        })
    },
    // 获取配色管理数据
    getThemeList(params) {
        return service({
            url: `${prefix}/theme`,
            method: 'get',
            params
        })
    },
};