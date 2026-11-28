//request.js
import axios from "axios";
import { applyAuthHeader, readBlobResponse, rejectRequest } from "./requestBoundary";
import router from '../router'
import Vue from 'vue';

let v = new Vue();
let lastErrorToast = { key: "", at: 0 };

function toastApiMessage(text) {
    if (!text || window.innerWidth <= 768) return;
    const now = Date.now();
    const prev = window.__kanbanFileErr || { key: "", at: 0 };
    if (text === prev.key && now - prev.at < 8000) return;
    window.__kanbanFileErr = { key: text, at: now };
    const iviewMsg = Vue.prototype.$Message;
    if (iviewMsg && iviewMsg.error) {
        iviewMsg.error({ content: text, duration: 8 });
        return;
    }
    if (Vue.prototype.$message) {
        Vue.prototype.$message({ message: text, type: "error", duration: 8000 });
    }
}

function toastFileLoadFail(response) {
    const url = (response.config && response.config.url) || "";
    const data = response.data || {};
    if (data.code === 0 || data.code == null) return;
    if (!/\/file\/(script|image|path)/.test(url)) return;
    toastApiMessage(data.message || "元件脚本加载失败");
}

/****** 创建axios实例 ******/

// axios.defaults.withCredentials = true
const service = axios.create({
    // baseURL: window._config.baseUrl,  // api的base_url
    baseURL: "/",
    timeout: 200000, // 请求超时时间
    withCredentials: true,
    headers: {

    }
});

const whiteCodeList = [-1, -2, -3, -40001, -40002, 200, 0, 2];

/****** request拦截器==>对请求参数做处理 ******/
service.interceptors.request.use(config => {
    return applyAuthHeader(config, sessionStorage.getItem("token"));
}, error => rejectRequest(error, value => v.$Message.warning(value)));

/****** respone拦截器==>对响应做处理 ******/
service.interceptors.response.use(
    response => {
        if ((response.config && response.config.responseType === "blob") ||
            (response.request && response.request.responseType === "blob")) {
            v.$Spin.hide();
            return readBlobResponse(response);

        } else {
            if (whiteCodeList.includes(response.data.code) || response.data.status == 'success' || response.data.message === 'invalid challenge code!') {
                toastFileLoadFail(response);
                return response.data;
            } else {
                if (window.innerWidth > 768) {
                    v.$Modal.warning({
                        title: "提示",
                        content: response.data.message,
                    })
                    if (response.config.url !== '/auth/oauth/challenge') {
                        v.$Modal.warning({
                            title: "提示",
                            content: response.data.message,
                        })

                    }
                }
                return response.data;
            }
        }
    },
    error => { //响应错误处理
        const status = error.response && error.response.status;
        const url = (error.config && error.config.url) || "";
        const method = ((error.config && error.config.method) || "get").toUpperCase();
        console.warn("[kanban-api]", method, url, status || error.message);

        // 本机未部署 MAPS message-api 时未读数 404，页面已有空态。其它 GET/5xx 仍要看见。
        const silentMessage404 =
            status === 404 && /message-api|\/api\/message\//.test(url);
        const silentUserDetail400 =
            status === 400 && /\/user\/detail/.test(url);
        if (!silentMessage404 && !silentUserDetail400 && window.innerWidth > 768 && status !== 401) {
            v.$message({
                message: "接口失败 HTTP " + (status || "?") + "：" + (url || error.message),
                type: "warning",
            });
        }

        if (error.response) {
            switch (error.response.status) {
                case 401:
                    if (!/flexible-kanban/.test((error.config && error.config.url) || '')) {
                        break;
                    }
                    sessionStorage.removeItem('token');
                    localStorage.removeItem('kanbanAuth');
                    sessionStorage.setItem("tab", "app列表");
                    sessionStorage.setItem("nav", "apps");
                    v.$message({
                        message: "请登录",
                        type: 'warning'
                    });
                    // 路由跳转 replace 会替换掉当前的 history 记录
                    router.replace({
                        path: '/',
                        query: { redirect: router.currentRoute.fullPath }
                    })
                    break;
            }
        }
        return Promise.reject(error)
    }
);

export default service;
