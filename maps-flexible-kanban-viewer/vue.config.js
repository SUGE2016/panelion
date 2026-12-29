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
    terser: { terserOptions: { compress: { passes: 2 } } },
    runtimeCompiler: true,
    devServer: { host: "127.0.0.1" },
    publicPath: "./",
    chainWebpack: (config) => {
        if (process.env.NODE_ENV === "production") {
            // Cache the compiler-enabled Vue host separately from other dependencies.
            config.optimization.get("splitChunks").cacheGroups.hostVue = {
                name: "host-vue",
                chunks: "initial",
                test: /[\\/]@vue[\\/]compat[\\/]/,
            };
        }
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
            },
        },
    },
    productionSourceMap: false,
    ...local,
}
