const path = require("path");
const legacy = path.resolve(__dirname, "legacy-runtime/node_modules");
let local = {}
try {
    local = require("./vue.config.local.js")
} catch (e) {
    local = {}
}

module.exports = {
    parallel: false,
    runtimeCompiler: true,
    devServer: { host: "127.0.0.1" },
    publicPath: "./",
    chainWebpack: (config) => {
        // Resolve Vue 2 peers from their workspace, but keep the shell on Vue 3.
        config.resolve.modules.add(legacy);
        config.resolve.alias
            .set("vue$", "@vue/compat/dist/vue.esm-bundler.js")
            .set("vue-demi$", path.join(legacy, "vue-demi/lib/v3/index.mjs"));
        config.module.rule("vue").use("vue-loader").tap(options => ({
            ...options,
            compilerOptions: { ...options.compilerOptions, compatConfig: { MODE: 2 } },
        }));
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
