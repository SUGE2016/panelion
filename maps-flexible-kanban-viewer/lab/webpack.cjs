const webpack = require('webpack');
const path = require('path');
const fs = require('fs');
const root = path.resolve(__dirname, '..');
const runtimeOnly = process.argv.includes('--runtime');
const out = path.join(root, runtimeOnly ? 'public/widget-runtime' : 'lab/out');
const legacy = path.join(root, 'legacy-runtime/node_modules');
process.chdir(root);
webpack(
  {
    mode: 'production',
    entry: runtimeOnly ? { vue2: './lab/lean.js' } : { host: './lab/host.js', vue2: './lab/vue2.js', lean: './lab/lean.js' },
    output: { path: out, filename: '[name].js', publicPath: '/widget-runtime/' },
    resolve: {
      modules: ['node_modules', legacy],
      alias: { '@': path.join(root, 'src'), vue$: path.join(legacy, 'vue/dist/vue.runtime.esm.js') }
    },
    module: {
      rules: [
        {
          test: /controls[.]scss$/,
          use: [
            'vue-style-loader', 'css-loader',
            {
              loader: 'postcss-loader',
              options: { postcssOptions: { config: false, plugins: ['postcss-discard-duplicates'] } }
            },
            {
              loader: 'sass-loader',
              options: { api: 'modern', sassOptions: { loadPaths: [legacy], style: 'compressed' } }
            }
          ]
        },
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
    if (runtimeOnly) return;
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
      process.stdout.write(`${ch.files.join(', ')} includes Vue 2: ${mods.includes('/vue/dist/vue.runtime.esm.js')}\n`);
      if (ch.names.includes('host') && mods.includes('/vue/dist/vue.runtime.esm.js')) process.exitCode = 1;
    }
    fs.writeFileSync(path.join(out, 'chunks.json'), JSON.stringify(info));
  }
);
