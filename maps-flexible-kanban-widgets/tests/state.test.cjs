const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const config = require('../packages/widgets/_config');
for (const name of ['Button','TextInput','NumberInput','Select']) {
  test(name + ' interprets disabled state explicitly', () => {
    const source = fs.readFileSync(path.join(__dirname, '../packages/widgets', name, 'src', name + '.vue'), 'utf8');
    const script = source.match(/<script>([\s\S]*?)<\/script>/)[1]
      .replace(/import[\s\S]*?from\s+["'][^"']+["'];?/g, '')
      .replace('export default', 'module.exports =');
    const context = { ...config, module: { exports: {} }, window: { widgetHost: {} } };
    vm.runInNewContext(script, context);
    const component = context.module.exports;
    for (const value of [false, 'false', 0, '0', '']) {
      assert.equal(component.computed.isDisabled.call({widgetstate:value}), false);
    }
    for (const value of [true, 'true', 1, '1']) {
      assert.equal(component.computed.isDisabled.call({widgetstate:value}), true);
    }
  });
}
