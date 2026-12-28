const webpack = require('webpack');
const path = require('path');
const fs = require('fs');
const root = path.resolve(__dirname, '..');
const out = path.join(root, 'lab/out');
process.chdir(root);
webpack(
  {
    mode: 'production',
    entry: { host: './lab/host.js', vue2: './lab/vue2.js', lean: './lab/lean.js' },
    output: { path: out, filename: '[name].js', publicPath: '/widget-runtime/' },
    resolve: {
      alias: { '@': path.join(root, 'src'), vue$: require.resolve('vue/dist/vue.esm.js') }
    },
    module: {
      rules: [
        { test: /[.]css$/, use: ['vue-style-loader', 'css-loader'] },
        { test: /[.](woff|ttf)$/, type: 'asset/inline' }
      ]
    },
    optimization: { splitChunks: false },
    devtool: false
  },
  (err, stats) => {
    if (err || stats.hasErrors()) {
      process.stderr.write(String(err || stats.toString({ all: false, errors: true })) + '\n');
      process.exitCode = 1;
      return;
    }
    const info = stats.toJson({
      all: false,
      chunks: true,
      dependentModules: true,
      chunkModules: true,
      nestedModules: true,
      modulesSpace: Infinity,
      chunkModulesSpace: Infinity
    });
    for (const ch of info.chunks) {
      const mods = JSON.stringify(ch.modules);
      process.stdout.write(`${ch.files.join(', ')} includes Vue 2: ${mods.includes('/vue/dist/vue.esm.js')}\n`);
      if (ch.names.includes('host') && mods.includes('/vue/dist/vue.esm.js')) process.exitCode = 1;
    }
    fs.writeFileSync(path.join(out, 'chunks.json'), JSON.stringify(info));
  }
);
