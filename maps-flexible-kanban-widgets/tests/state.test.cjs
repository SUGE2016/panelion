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

test('suffix text and an ordered key sequence strip framing and submit just once', () => {
  const { mount, key, events } = scannerFixture();
  const input = mount('scan');
  input.loadConfig({ submitKey: 'Custom', scanPrefix: 'S:', scanSuffix: '##', scanKeys: 'Enter Tab' });
  for (const ch of 'S:ABC##') key(ch);
  assert.equal(key('Tab'), false);
  assert.equal(key('Enter'), true);
  assert.deepEqual(events, []);
  assert.equal(key('Tab'), true);
  assert.equal(input.value, 'ABC');
  key('Enter'); key('Tab');
  for (const ch of 'S:DEF##') key(ch);
  key('Enter'); key('Tab');
  assert.equal(input.value, 'DEF');
  assert.deepEqual(events, ['scan', 'scan']);
});

test('function keys and printable delimiters work on the focused input', () => {
  const { mount, events } = scannerFixture();
  const input = mount('scan');
  input.loadConfig({ submitKey: 'Custom', scanKeys: 'F8' });
  input.onInput({ target: { value: 'SKU1' } });
  const press = (props) => input.onKeydown({ key: 'F8', preventDefault() {}, ...props });
  press({ ctrlKey: true }); press({ repeat: true }); press({ keyCode: 229 });
  assert.equal(events.length, 0);
  press();
  input.loadConfig({ submitKey: 'Text', scanSuffix: 'END' });
  input.onInput({ target: { value: 'SKU2EN' } });
  assert.equal(events.length, 1);
  input.onInput({ target: { value: 'SKU2END' } });
  assert.equal(input.value, 'SKU2');
  assert.equal(events.length, 2);
});

test('incomplete custom settings, missing prefix and interrupted sequences never submit', () => {
  const { mount, key, events } = scannerFixture();
  const input = mount('scan');
  input.loadConfig({ submitKey: 'Text' });
  key('X'); key('Enter');
  input.loadConfig({ submitKey: 'Custom' });
  key('Enter');
  input.loadConfig({ submitKey: 'Custom', scanKeys: 'F8 Tab', scanPrefix: 'P' });
  key('F8'); key('Tab');
  input.onInput({ target: { value: 'PX' } });
  key('F8'); key('Y'); key('Tab');
  key('F8'); input.resetSequence(); key('Tab');
  assert.deepEqual(events, []);
});
