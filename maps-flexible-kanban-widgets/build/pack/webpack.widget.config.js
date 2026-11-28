const path = require("path");

function packRequire(name) {
  return require(path.join(__dirname, "node_modules", name));
}

const webpack = packRequire("webpack");
const TerserPlugin = packRequire("terser-webpack-plugin");

function packModules() {
  return path.join(__dirname, "node_modules");
}

function postcssPlugins() {
  return [
    packRequire("autoprefixer"),
    packRequire("postcss-pxtorem")({
      rootValue: 192,
      propList: ["*", "!font-size"],
    }),
  ];
}

function cssUse(extra) {
  const use = [
    "vue-style-loader",
    { loader: "css-loader", options: { esModule: false, importLoaders: extra ? 2 : 1 } },
    {
      loader: "postcss-loader",
      options: {
        postcssOptions: { config: false, plugins: postcssPlugins() },
      },
    },
  ];
  if (extra) use.push(extra);
  return use;
}

function sassUse(projectRoot) {
  return cssUse({
    loader: "sass-loader",
    options: {
      implementation: packRequire("sass"),
      sassOptions: {
        includePaths: [
          path.resolve(projectRoot, "src"),
          path.resolve(projectRoot, "packages"),
          path.join(__dirname, "sass-root"),
        ],
        silenceDeprecations: ["legacy-js-api", "import"],
      },
    },
  });
}

function assetRule() {
  return {
    test: /\.(png|jpe?g|gif|svg|webp|bmp|ico|woff2?|eot|ttf|otf|mp4|webm|mp3|wav)$/i,
    loader: "url-loader",
    options: { limit: Number.MAX_SAFE_INTEGER, esModule: false },
  };
}

function shared(options) {
  const modules = packModules();
  const rootModules = path.resolve(options.projectRoot, "node_modules");
  return {
    name: options.name,
    mode: options.minify ? "production" : "development",
    context: __dirname,
    output: {
      path: options.outputDir,
      filename: `${options.name}.js`,
      publicPath: "",
      library: { name: "__WIDGET__", type: "assign" },
    },
    devtool: options.sourceMap ? "source-map" : false,
    resolveLoader: { modules: [modules, rootModules] },
    plugins: [
      new webpack.NormalModuleReplacementPlugin(/^__WIDGET_COMPONENT__$/, options.componentFile),
      new webpack.DefinePlugin({
        "process.env.NODE_ENV": JSON.stringify(options.minify ? "production" : "development"),
        __WIDGET_NAME__: JSON.stringify(options.name),
        __WIDGET_TAG__: JSON.stringify(options.tag),
        __VUE_OPTIONS_API__: "true",
        __VUE_PROD_DEVTOOLS__: "false",
        __VUE_PROD_HYDRATION_MISMATCH_DETAILS__: "false",
      }),
    ],
    optimization: {
      minimize: options.minify,
      splitChunks: false,
      runtimeChunk: false,
      minimizer: options.minify
        ? [
            new TerserPlugin({
              parallel: false,
              extractComments: false,
              terserOptions: {
                compress: { negate_iife: false },
                output: { comments: false },
              },
            }),
          ]
        : [],
    },
    performance: { hints: false },
    ignoreWarnings: [/export 'default' \(imported as 'style0'\)/],
    stats: "errors-warnings",
    cache: false,
    infrastructureLogging: { level: "error" },
  };
}

function createVue2Config(options) {
  const { VueLoaderPlugin } = packRequire("vue-loader");
  const modules = packModules();
  const base = shared(options);
  return Object.assign({}, base, {
    entry: path.join(__dirname, "widget-export-entry.js"),
    resolve: {
      extensions: [".js", ".vue", ".json"],
      modules: [modules, path.resolve(options.projectRoot, "node_modules")],
      alias: {
        vue$: path.join(modules, "vue/dist/vue.esm.js"),
        vue: path.join(modules, "vue"),
        vuex: path.join(modules, "vuex"),
        axios: path.join(modules, "axios"),
        echarts: path.join(modules, "echarts"),
        "element-ui": path.join(modules, "element-ui"),
        "vue-template-compiler": path.join(modules, "vue-template-compiler"),
      },
    },
    externalsType: "window",
    externals: { vue: "vue", vuex: "vuex", axios: "Axios" },
    module: {
      rules: [
        { test: /\.vue$/, loader: "vue-loader" },
        {
          test: /\.js$/,
          exclude: /node_modules/,
          loader: "babel-loader",
          options: {
            babelrc: false,
            configFile: false,
            presets: [[packRequire("@babel/preset-env"), { modules: "commonjs" }]],
          },
        },
        { test: /\.css$/, use: cssUse() },
        { test: /\.s[ac]ss$/i, use: sassUse(options.projectRoot) },
        assetRule(),
      ],
    },
    plugins: [new VueLoaderPlugin()].concat(base.plugins),
  });
}

function createVue3Config(options) {
  const { VueLoaderPlugin } = packRequire("vue-loader-v17");
  const modules = packModules();
  const vue3 = path.join(modules, "vue3");
  const base = shared(options);
  return Object.assign({}, base, {
    entry: path.join(__dirname, "widget-export-entry-vue3.js"),
    resolve: {
      extensions: [".js", ".vue", ".json"],
      modules: [modules, path.resolve(options.projectRoot, "node_modules")],
      alias: {
        vue$: path.join(vue3, "dist/vue.esm-bundler.js"),
        vue: vue3,
      },
    },
    externalsType: "window",
    externals: { vue: "Vue3" },
    module: {
      rules: [
        { test: /\.vue$/, loader: path.join(modules, "vue-loader-v17") },
        {
          test: /\.js$/,
          exclude: /node_modules/,
          loader: "babel-loader",
          options: {
            babelrc: false,
            configFile: false,
            presets: [[packRequire("@babel/preset-env"), { modules: "commonjs" }]],
          },
        },
        { test: /\.css$/, use: cssUse() },
        { test: /\.s[ac]ss$/i, use: sassUse(options.projectRoot) },
        assetRule(),
      ],
    },
    plugins: [new VueLoaderPlugin()].concat(base.plugins),
  });
}

function createReactConfig(options) {
  const modules = packModules();
  const base = shared(options);
  return Object.assign({}, base, {
    entry: path.join(__dirname, "widget-export-entry-react.js"),
    resolve: {
      extensions: [".js", ".jsx", ".json"],
      modules: [modules, path.resolve(options.projectRoot, "node_modules")],
    },
    externalsType: "window",
    externals: {
      react: "React",
      "react-dom": "ReactDOM",
      "react-dom/client": "ReactDOM",
    },
    module: {
      rules: [
        {
          test: /\.jsx?$/,
          exclude: /node_modules/,
          loader: "babel-loader",
          options: {
            babelrc: false,
            configFile: false,
            presets: [
              [packRequire("@babel/preset-env"), { modules: "commonjs" }],
              [packRequire("@babel/preset-react"), { runtime: "automatic" }],
            ],
          },
        },
        { test: /\.css$/, use: cssUse() },
        assetRule(),
      ],
    },
  });
}

function createRuntimeWebpackConfig(options) {
  const modules = packModules();
  const vue3 = path.join(modules, "vue3");
  const isVue3 = options.runtime === "vue3";
  return {
    name: `runtime-${options.runtime}`,
    mode: options.minify ? "production" : "development",
    context: __dirname,
    entry: path.join(__dirname, isVue3 ? "runtime-entry-vue3.js" : "runtime-entry-react.js"),
    output: {
      path: options.outputDir,
      filename: `${options.runtime}.js`,
      publicPath: "",
    },
    resolve: {
      extensions: [".js", ".json"],
      modules: [modules],
      alias: isVue3
        ? {
            vue$: path.join(vue3, "dist/vue.runtime.esm-bundler.js"),
            vue: vue3,
          }
        : {},
    },
    plugins: [
      new webpack.DefinePlugin({
        "process.env.NODE_ENV": JSON.stringify(options.minify ? "production" : "development"),
        __VUE_OPTIONS_API__: "true",
        __VUE_PROD_DEVTOOLS__: "false",
        __VUE_PROD_HYDRATION_MISMATCH_DETAILS__: "false",
      }),
    ],
    optimization: {
      minimize: options.minify,
      splitChunks: false,
      runtimeChunk: false,
    },
    performance: { hints: false },
    stats: "errors-warnings",
    cache: false,
    infrastructureLogging: { level: "error" },
  };
}

function createWidgetWebpackConfig(options) {
  const runtime = options.runtime || "vue2";
  if (runtime === "vue3") return createVue3Config(options);
  if (runtime === "react") return createReactConfig(options);
  if (runtime !== "vue2") {
    throw new Error(`不支持的 runtime：${runtime}`);
  }
  return createVue2Config(options);
}

module.exports = createWidgetWebpackConfig;
module.exports.createRuntimeWebpackConfig = createRuntimeWebpackConfig;
