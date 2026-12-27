let local = {}
try {
    local = require("./vue.config.local.js")
} catch (e) {
    local = {}
}

module.exports = {
    runtimeCompiler: true,
    devServer: { host: "127.0.0.1" },
    publicPath: "./",
    chainWebpack: (config) => {
        config.plugin("html").tap((args) => {
            args[0].title = "Panelion";
            return args;
        });
    },
    css: {
        loaderOptions: {
            scss: {
                api: "modern",
                sassOptions: { loadPaths: [__dirname] },
                additionalData: `@use "src/assets/styles/global.scss";`,
            },
        },
    },
    productionSourceMap: false,
    ...local,
}
