// Vue 3 and React use onCommit for a Viewer listener named "commit".
module.exports = function widgetProps(element) {
  const props = Object.assign({}, element.widgetProps || {});
  const listeners = element.widgetListeners || {};
  Object.keys(listeners).forEach((name) => {
    props["on" + name.charAt(0).toUpperCase() + name.slice(1)] = listeners[name];
  });
  return props;
};
