const path = require('path');
const base = require('./base.cjs');
const deps = path.resolve(__dirname, '../deps/node_modules');
module.exports = {
  ...base,
  parallel: false,
  chainWebpack(config) {
    base.chainWebpack(config);
    config.entry('app').prepend(path.join(deps, 'element-plus/theme-chalk/base.css'));
    config.resolve.alias
      .set('vue$', path.join(deps, '@vue/compat/dist/vue.esm-bundler.js'))
      .set('element-ui/lib/message$', path.join(deps, 'element-plus/es/components/message/index.mjs'))
      .set('element-ui/lib/theme-chalk/message.css$', path.join(deps, 'element-plus/theme-chalk/el-message.css'))
      .set('vue-demi$', path.join(__dirname, 'node_modules/vue-demi/lib/v3/index.mjs'));
    config.module.rule('vue').use('vue-loader').tap(options => ({
      ...options,
      compiler: require(path.join(deps, '@vue/compiler-dom')),
      compilerOptions: { ...options.compilerOptions, compatConfig: { MODE: 2 } },
    }));
  },
};
