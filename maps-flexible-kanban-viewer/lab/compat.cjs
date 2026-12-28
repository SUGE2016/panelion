// Keep the Vue 3 compiler and the Vue 2 widget build in separate module trees.
const fs = require('fs');
const path = require('path');
const { execFileSync } = require('child_process');
const viewer = path.resolve(__dirname, '..');
const out = path.join(__dirname, 'out');
const deps = path.join(out, 'deps/node_modules');
const profile = process.argv[2] || 'lean';
if (!['lean', 'vue2'].includes(profile)) throw new Error('Use lean or vue2');
const dir = fs.mkdtempSync(path.join(out, 'viewer-'));
const modules = path.join(dir, 'node_modules');
fs.mkdirSync(modules);
for (const name of fs.readdirSync(path.join(viewer, 'node_modules'))) {
  const root = name === 'vue' ? deps : path.join(viewer, 'node_modules');
  fs.symlinkSync(path.join(root, name), path.join(modules, name));
}
for (const file of ['src', 'public', 'babel.config.js', 'package.json', 'postcss.config.js',
    '.eslintrc.js', '.browserslistrc']) {
  fs.cpSync(path.join(viewer, file), path.join(dir, file), { recursive: true });
}
// Vue 2 keeps its original control registry. The compat shell registers its own controls only.
fs.copyFileSync(path.join(__dirname, 'shell-ui.js'), path.join(dir, 'src/util/element.js'));
fs.copyFileSync(path.join(viewer, 'vue.config.js'), path.join(dir, 'base.cjs'));
fs.copyFileSync(path.join(__dirname, 'compat-config.cjs'), path.join(dir, 'vue.config.js'));
const dist = path.join(out, 'compat');
execFileSync(process.execPath, [require.resolve('@vue/cli-service/bin/vue-cli-service.js'),
  'build', '--dest', dist], { cwd: dir, stdio: 'inherit' });
fs.copyFileSync(path.join(out, profile + '.js'), path.join(dist, 'widget-runtime/vue2.js'));
