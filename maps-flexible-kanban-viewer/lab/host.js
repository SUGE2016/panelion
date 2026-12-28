import { EventEmitter } from 'events';
import { installHost, registerWidget } from '../src/util/host';
import { evalWidgetPack, resolveWidgetTag, ensureRuntime } from '../src/util/loadWidget';
const emitter = new EventEmitter();
const bus = {
  $on: emitter.on.bind(emitter),
  $emit: emitter.emit.bind(emitter),
  $off: (k, f) => (f ? emitter.off(k, f) : emitter.removeAllListeners(k))
};
window.legacyBus = bus;
const store = {
  state: {
    widgets: { pageDataProperties: { B_Iframe: { config: { src: 'http://localhost/frame' } } } }
  }
};
const host = installHost({ store, bus, runtimeBase: '/widget-runtime/' });
const active = new Map();
async function mount(id, raw, props = {}, pageId = 'page1') {
  const pack = evalWidgetPack(raw);
  const tag = await resolveWidgetTag(pack);
  const el = document.createElement(tag);
  const release = registerWidget(id, { ...pack, pageId });
  el.widgetProps = { id, pageId, ...props };
  el.widgetListeners = { init: () => {} };
  active.set(id, { el, release });
  document.querySelector('main').appendChild(el);
  return tag;
}
function clear() {
  for (const { el, release } of active.values()) {
    el.remove();
    release();
  }
  active.clear();
}
window.probe = { host, mount, clear, active, ensureRuntime, emitter, properties: store.state.widgets.pageDataProperties };
