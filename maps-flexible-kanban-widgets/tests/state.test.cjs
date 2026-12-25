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

function scannerFixture() {
  const listeners = new Set();
  const events = [];
  const window = {
    addEventListener(_, fn) { listeners.add(fn); },
    removeEventListener(_, fn) { listeners.delete(fn); },
  };
  const script = fs.readFileSync(path.join(__dirname, '../packages/widgets/TextInput/src/TextInput.vue'), 'utf8')
    .match(/<script>([\s\S]*?)<\/script>/)[1].replace(/^import .*$/gm, '').replace('export default', 'module.exports =');
  function mount(id, submitKey) {
    const context = { window, module: {}, host: () => ({ emit: e => events.push(e.id) }) };
    vm.runInNewContext(script, context);
    const c = context.module.exports;
    const item = { id, ...c.data(), ...c.methods, widgetstate: 'false' };
    for (const [name, get] of Object.entries(c.computed)) Object.defineProperty(item, name, { get });
    item._onIdleKey = e => item.onIdleKey(e);
    item.loadConfig({ submitKey });
    item.bindIdle();
    return item;
  }
  function key(key, props = {}) {
    let stopped = false;
    for (const fn of listeners) fn({ key, preventDefault() { stopped = true; }, ...props });
    return stopped;
  }
  return { mount, key, events, listeners };
}

test('scanner hands off capture and obeys configured suffix without stealing navigation', () => {
  const { mount, key, listeners, events } = scannerFixture();
  const a = mount('a');
  const b = mount('b', 'Tab');
  assert.equal(listeners.size, 1);
  key('X'); assert.equal(key('Tab'), false); key('Enter');
  assert.deepEqual(events, ['a']);
  a.unbindIdle();
  assert.equal(listeners.size, 1);
  assert.equal(key('Tab'), false);
  key('Y'); key('Enter'); key('Tab', {shiftKey:true}); key('Tab', {isComposing:true});
  assert.deepEqual(events, ['a']);
  assert.equal(key('Tab'), true);
  assert.deepEqual(events, ['a', 'b']);
  b.unbindIdle();
  assert.equal(listeners.size, 0);
});

test('focused input accepts either suffix once per scan and ignores IME confirmation', () => {
  const { mount, events } = scannerFixture();
  const a = mount('a', 'Either');
  a.onInput({target:{value:'XYZ'}});
  const press = (key, extras) => a.onKeydown({key, preventDefault() {}, ...extras});
  press('Enter', {isComposing:true});
  assert.equal(events.length, 0);
  press('Tab'); press('Enter');
  assert.equal(events.length, 1);
  a.onInput({target:{value:'XYZ'}});
  press('NumpadEnter');
  assert.equal(events.length, 2);
});
