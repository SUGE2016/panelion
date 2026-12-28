// Vue 3 migration builds can expose a 2.x compatibility version.
export function isVue2Runtime(runtime) {
    return typeof runtime === "function" && /^2[.]/.test(runtime.version) &&
        !runtime.version.includes("-compat:") && typeof runtime.configureCompat !== "function";
}

export const px2rem = (px) => {
    if (/%/ig.test(px)) { // 有百分号%，特殊处理，表述pc是一个有百分号的数，比如：90%
        return px
    } else {
        return (parseFloat(px) / 192) + 'rem'
    }
};
export const getAuthorities = () => {
    let authorities = sessionStorage.getItem('authorities') ? JSON.parse(sessionStorage.getItem('authorities')) : {};
    return authorities;
};

// Keep the detached runtime on the host's existing authenticated client.
export function legacyWidgetApi(bus) {
    const api = bus.$widget;
    if (!api) return { px2rem, getAuthorities };
    // Page navigation replaces callbacks such as reload and fullScreen.
    return Object.assign(Object.create(api), {
        service(request) {
            const url = new URL(request.url, window.location.href);
            if (!/^https?:$/.test(url.protocol) || url.origin !== window.location.origin) {
                return Promise.reject(new Error("External widget request"));
            }
            return api.service({ ...request, url: url.href, baseURL: "/" });
        },
    });
}
